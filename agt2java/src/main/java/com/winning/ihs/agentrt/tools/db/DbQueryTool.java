package com.winning.ihs.agentrt.tools.db;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.tools.base.ToolScope;
import com.winning.ihs.agentrt.tools.base.ToolDefintion;
import com.winning.ihs.agentrt.tools.base.ToolInfo;
import org.springframework.ai.tool.annotation.Tool;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.DatasourceConfig;
import org.springframework.ai.tool.annotation.ToolParam;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
    * DB query tool — 按数字空间 Scope 合并后的数据源执行只读 SQL
 */
public class DbQueryTool extends DbTool {

    private static final String PROMPT_EN =
            "Execute a read-only SQL query against the session datasource and return the result set as JSON.\n\n" +
            "- Takes a SQL query string, optional datasource name, and optional timeout (default 30 seconds, max 120 seconds)\n" +
            "- If datasource is omitted, uses the session default (merged from system → agent → doppel scope)\n" +
            "- Before writing SQL, use db_schema for dialect/sql_hint and db_help for table columns\n" +
            "- To count domains/tables, use db_schema(action=datasources/domains); do not query ALL_TABLES/USER_TABLES/information_schema via db_query\n" +
            "- Only query tables that appear in db_schema/db_help; invented table names are rejected before execution\n" +
            "- Executes SELECT queries only; DML is rejected\n" +
            "- Returns JSON array where each element is a row object\n" +
            "- Results are capped at 5000 rows\n" +
            "- Supports multiple named datasources; user can switch datasource in the session UI or by asking you to switch";
    private static final String PROMPT_ZH =
            "对当前会话数据源执行只读 SQL 查询，以 JSON 格式返回结果集。\n\n" +
            "- 接收 SQL 查询字符串、可选数据源名称和可选超时时间（默认30秒，最大120秒）\n" +
            "- 如果未指定数据源，使用会话默认数据源（按 system → agent → 分身 Scope 合并）\n" +
            "- 写 SQL 前用 db_schema 查看 dialect/sql_hint，用 db_help 查看表字段\n" +
            "- 统计域数/表数请用 db_schema(action=datasources/domains)，禁止用 db_query 查 ALL_TABLES/USER_TABLES/information_schema\n" +
            "- 只能查询 db_schema/db_help 中已登记的表；臆造表名会在执行前被拒绝\n" +
            "- 仅执行 SELECT 查询；DML 语句会被拒绝\n" +
            "- 返回 JSON 数组，每个元素是一个行对象\n" +
            "- 结果上限为 5000 行\n" +
            "- 支持多个命名数据源；用户可在前台切换，也可口头要求切换数据源";
    @Deprecated
    public static String prompt() {
        return legacyPrompt(PROMPT_EN, PROMPT_ZH);
    }


    @Override
    public boolean isRegistered(ToolScope scope) {
        return DbQueryTool.hasConfig();
    }

    @Override
    public ToolInfo info() {
        return define();
    }


    /** Check if DB configuration is available */
    public static boolean hasConfig() {
        return DbConfigLoader.hasConfig();
    }

    public DbQueryTool() { INSTANCE = this; }
    public static volatile DbQueryTool INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(DbQueryTool.class);
    public static final String TOOL_ID = "db_query";
    private static final int MAX_ROWS = 5000;
    private static final int DEFAULT_TIMEOUT = 30;
    private static final int MAX_TIMEOUT = 120;
    private static final Pattern FORBIDDEN_PATTERN = Pattern.compile(
            "^\\s*(INSERT|UPDATE|DELETE|DROP|ALTER|CREATE|TRUNCATE|EXEC|EXECUTE|GRANT|REVOKE|DENY|MERGE|REPLACE)\\b",
            Pattern.CASE_INSENSITIVE);

    @Tool(name = "db_query", description = "Execute a read-only SQL query against the database (SELECT only)")
    public Map<String, Object> execute(
            @ToolParam(description = "The SQL SELECT query to execute") String sql,
            @ToolParam(description = "Query timeout in seconds, 1-120, default 30", required = false) Integer timeoutSeconds,
            @ToolParam(description = "Named datasource from configuration. Omit for session default.", required = false) String datasource) {
        // SQL 输入验证先行 — 空值和关键词检查不依赖数据源配置
        if (sql == null || sql.isBlank()) return Map.of("error", "SQL query is required");
        String cleanSql = stripComments(sql).trim();
        if (FORBIDDEN_PATTERN.matcher(cleanSql).find()) {
            return Map.of("error", "Only SELECT queries are allowed. "
                    + "INSERT, UPDATE, DELETE, DROP, ALTER, CREATE, TRUNCATE, EXEC, GRANT, REVOKE, DENY, MERGE are forbidden.");
        }

        DbScopeResult scope = DbScopeResolver.resolveForRequest();
        if (!scope.hasAny()) {
            return Map.of("error", "db_query is disabled: no valid datasource found in current dgspace scope");
        }
        if (!WorkspaceDbGate.isDbAvailableForCurrentSession()) {
            return Map.of("error", "db_query is disabled: no datasource selected or connected in workspace");
        }
        String dsName;
        if (datasource != null && !datasource.isBlank()) {
            dsName = datasource.trim();
            if (!scope.datasources().containsKey(dsName)) {
                List<String> available = new ArrayList<>(scope.datasources().keySet());
                return Map.of("error", "Datasource \"" + dsName + "\" not found. Available: " + available);
            }
            DbToolSupport.persistDatasourcePreference(datasource);
        } else {
            dsName = scope.resolveName(null);
        }
        String sessionId = RequestCtx.currentSessionId();
        log.info("=== Tool call: db_query === session={}, datasource={}, timeout={}, scope={}",
                sessionId, dsName, timeoutSeconds, scope.scopeKey());
        if (cleanSql.length() > 200) {
            log.info("db_query audit session={} ds={} sql={}…", sessionId, dsName, cleanSql.substring(0, 200));
        } else {
            log.info("db_query audit session={} ds={} sql={}", sessionId, dsName, cleanSql);
        }
        String catalogError = validateCatalogTables(scope, dsName, cleanSql);
        if (catalogError != null) {
            log.warn("db_query blocked unknown tables session={} ds={} sql={}", sessionId, dsName, cleanSql);
            return Map.of("error", catalogError, "output", catalogError);
        }
        if (dsName == null) {
            return Map.of("error", "No datasource available in current scope");
        }
        DatasourceConfig dsConfig = WorkspaceDbService.INSTANCE != null
                ? WorkspaceDbService.INSTANCE.resolveEffectiveConfig(scope, dsName)
                : scope.datasources().get(dsName);
        if (dsConfig == null) {
            return Map.of("error", "No datasource available in current scope");
        }
        DbDialect.Type dialect = DbDialect.detect(dsConfig);
        boolean zh = "zh".equals(AgentRTProp.INSTANCE.getLanguage());
        String poolKey = scope.scopeKey() + ":" + dsName;
        DbConnectionPool.evict(poolKey);
        DataSource ds = DbConnectionPool.getOrCreatePool(poolKey, dsConfig);
        int timeout = timeoutSeconds != null ? Math.min(Math.max(timeoutSeconds, 1), MAX_TIMEOUT) : DEFAULT_TIMEOUT;
        try (Connection conn = ds.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.setQueryTimeout(timeout);
            try (ResultSet rs = stmt.executeQuery(cleanSql)) {
                ResultSetMetaData meta = rs.getMetaData();
                int columnCount = meta.getColumnCount();
                List<String> columns = new ArrayList<>();
                for (int i = 1; i <= columnCount; i++) columns.add(meta.getColumnName(i));
                List<Map<String, Object>> rows = new ArrayList<>();
                int rowCount = 0;
                while (rs.next() && rowCount < MAX_ROWS) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    for (int i = 1; i <= columnCount; i++) row.put(meta.getColumnName(i), rs.getObject(i));
                    rows.add(row);
                    rowCount++;
                }
                boolean truncated = rs.next();
                if (truncated) log.warn("db_query result truncated at {} rows (datasource={})", MAX_ROWS, dsName);
                StringBuilder json = new StringBuilder();
                json.append("[\n");
                for (int i = 0; i < rows.size(); i++) {
                    if (i > 0) json.append(",\n");
                    json.append("  {");
                    Map<String, Object> row = rows.get(i);
                    boolean first = true;
                    for (Map.Entry<String, Object> entry : row.entrySet()) {
                        if (!first) json.append(", ");
                        json.append("\"").append(escapeJson(entry.getKey())).append("\": ");
                        Object val = entry.getValue();
                        if (val == null) json.append("null");
                        else if (val instanceof Number || val instanceof Boolean) json.append(val);
                        else json.append("\"").append(escapeJson(String.valueOf(val))).append("\"");
                        first = false;
                    }
                    json.append("}");
                }
                json.append("\n]");
                Map<String, Object> metadata = new LinkedHashMap<>();
                metadata.put("rows", rowCount);
                metadata.put("columns", columns);
                metadata.put("datasource", dsName);
                metadata.put("dialect", DbDialect.label(dialect));
                metadata.put("scope", scope.scopeKey());
                metadata.put("truncated", truncated);
                List<String> crossHints = buildCrossDatasourceHints(scope, dsName, cleanSql);
                if (!crossHints.isEmpty()) {
                    metadata.put("cross_datasource_hints", crossHints);
                }
                return Map.of(
                        "title", "Query result: " + rowCount + " row(s)" + (truncated ? " (truncated at " + MAX_ROWS + ")" : ""),
                        "metadata", metadata, "output", json.toString());
            }
        } catch (Exception e) {
            String message = DbDialect.enrichError(dialect, cleanSql, e.getMessage(), zh);
            log.error("db_query error: {}", message);
            return Map.of(
                    "error", "Query execution failed: " + message,
                    "output", "Error: " + message,
                    "dialect", DbDialect.label(dialect));
        }
    }

    static String stripComments(String sql) {
        return sql.replaceAll("/\\*.*?\\*/", " ").replaceAll("--[^\n]*", " ");
    }

    /** 表模型已加载时，拒绝 SQL 中未登记的表名（跨数据源表仍放行，由 soft hint 处理） */
    static String validateCatalogTables(DbScopeResult scope, String dsName, String sql) {
        SchemaIndex index = SchemaIndex.Cache.getOrBuild(scope);
        if (!index.hasAny()) {
            return null;
        }
        List<String> unknown = new ArrayList<>();
        for (String table : SqlTableExtractor.extractTableNames(sql)) {
            if (index.findTable(dsName, table) != null) {
                continue;
            }
            if (index.findTableAnyDatasource(table) != null) {
                continue;
            }
            unknown.add(table);
        }
        if (unknown.isEmpty()) {
            return null;
        }
        boolean zh = DbToolSupport.isZh();
        boolean allMetadata = unknown.stream().allMatch(DbDialect::isSystemMetadataObject);
        if (allMetadata) {
            if (zh) {
                return "SQL 引用了数据库系统元数据视图 " + unknown
                        + "，db_query 不允许查询系统视图。"
                        + " 统计域数/表数请用 db_schema(action=datasources) 或 db_schema(action=domains)；"
                        + "查业务表请用 db_schema(action=search_tables) + db_help。";
            }
            return "SQL references system metadata view(s) " + unknown
                    + "; db_query cannot query system views. "
                    + "Count domains/tables with db_schema(action=datasources) or db_schema(action=domains); "
                    + "find business tables with db_schema(action=search_tables) + db_help.";
        }
        if (zh) {
            return "SQL 引用了未在表模型中登记的表: " + unknown
                    + "。请用 db_schema(action=search_tables) 搜业务表名，db_help 查字段；"
                    + "统计域数/表数用 db_schema(action=datasources/domains)；禁止臆造表名。";
        }
        return "SQL references table(s) not in schema catalog: " + unknown
                + ". Use db_schema(action=search_tables) and db_help for business tables; "
                + "count domains/tables with db_schema(action=datasources/domains); do not invent table names.";
    }

    private static List<String> buildCrossDatasourceHints(DbScopeResult scope, String dsName, String sql) {
        SchemaIndex index = SchemaIndex.Cache.getOrBuild(scope);
        List<String> hints = new ArrayList<>();
        boolean zh = DbToolSupport.isZh();
        for (String table : SqlTableExtractor.extractTableNames(sql)) {
            if (index.findTable(dsName, table) != null) {
                continue;
            }
            String other = index.findOtherDatasourceForTable(dsName, table);
            if (other != null) {
                hints.add(zh
                        ? "表 " + table + " 可能属于数据源 " + other + "，请分别查询"
                        : "Table " + table + " may belong to datasource " + other + "; query separately");
            }
        }
        return hints;
    }

    private static String escapeJson(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t");
    }

    public static ToolInfo define() {
        return ToolDefintion.define(TOOL_ID, "Query database",
                """
                {
                  "type": "object",
                  "properties": {
                    "sql": { "type": "string", "description": "The SQL query to execute (SELECT only)" },
                    "timeout_seconds": { "type": "number", "minimum": 1, "maximum": 120, "description": "Query timeout in seconds (default 30, max 120)" },
                    "datasource": { "type": "string", "description": "Named datasource from configuration. Omit for session default." }
                  },
                  "required": ["sql"]
                }
                """, PROMPT_EN, PROMPT_ZH);
    }
}
