package com.winning.ihs.agentrt.tools.db;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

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
public class DbQueryTool {

    private static final String PROMPT_EN =
            "Execute a read-only SQL query against the session datasource and return the result set as JSON.\n\n" +
            "- Takes a SQL query string, optional datasource name, and optional timeout (default 30 seconds, max 120 seconds)\n" +
            "- If datasource is omitted, uses the session default (merged from system → agent → doppel scope)\n" +
            "- Check the <datasources> block in system context for dialect (oracle/postgresql/mysql) and sql_hint before writing SQL\n" +
            "- Executes SELECT queries only; DML is rejected\n" +
            "- Returns JSON array where each element is a row object\n" +
            "- Results are capped at 5000 rows\n" +
            "- Supports multiple named datasources; user can switch datasource in the session UI or by asking you to switch";
    private static final String PROMPT_ZH =
            "对当前会话数据源执行只读 SQL 查询，以 JSON 格式返回结果集。\n\n" +
            "- 接收 SQL 查询字符串、可选数据源名称和可选超时时间（默认30秒，最大120秒）\n" +
            "- 如果未指定数据源，使用会话默认数据源（按 system → agent → 分身 Scope 合并）\n" +
            "- 写 SQL 前先看系统上下文 <datasources> 中的 dialect 与 sql_hint，按数据库方言编写语句\n" +
            "- 仅执行 SELECT 查询；DML 语句会被拒绝\n" +
            "- 返回 JSON 数组，每个元素是一个行对象\n" +
            "- 结果上限为 5000 行\n" +
            "- 支持多个命名数据源；用户可在前台切换，也可口头要求切换数据源";
    public static String prompt() {
        return "zh".equals(AgentRTProp.INSTANCE.getLanguage()) ? PROMPT_ZH : PROMPT_EN;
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
        DbScopeResult scope = DbScopeResolver.resolveForRequest();
        if (!scope.hasAny()) {
            return Map.of("error", "db_query is disabled: no valid datasource found in current dgspace scope");
        }
        String dsName;
        if (datasource != null && !datasource.isBlank()) {
            dsName = datasource.trim();
            if (!scope.datasources().containsKey(dsName)) {
                List<String> available = new ArrayList<>(scope.datasources().keySet());
                return Map.of("error", "Datasource \"" + dsName + "\" not found. Available: " + available);
            }
        } else {
            dsName = scope.resolveName(null);
        }
        log.info("=== Tool call: db_query === datasource={}, timeout={}, scope={}", dsName, timeoutSeconds, scope.scopeKey());
        if (sql == null || sql.isBlank()) return Map.of("error", "SQL query is required");
        String cleanSql = stripComments(sql).trim();
        if (FORBIDDEN_PATTERN.matcher(cleanSql).find()) {
            return Map.of("error", "Only SELECT queries are allowed. "
                    + "INSERT, UPDATE, DELETE, DROP, ALTER, CREATE, TRUNCATE, EXEC, GRANT, REVOKE, DENY, MERGE are forbidden.");
        }
        if (dsName == null) {
            return Map.of("error", "No datasource available in current scope");
        }
        DatasourceConfig dsConfig = scope.datasources().get(dsName);
        DbDialect.Type dialect = DbDialect.detect(dsConfig);
        boolean zh = "zh".equals(AgentRTProp.INSTANCE.getLanguage());
        String poolKey = scope.scopeKey() + ":" + dsName;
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
