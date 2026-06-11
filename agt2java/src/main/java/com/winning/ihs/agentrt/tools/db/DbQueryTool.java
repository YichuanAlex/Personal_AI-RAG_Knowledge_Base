package com.winning.ihs.agentrt.tools.db;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.tools.base.ToolDefintion;
import com.winning.ihs.agentrt.tools.base.ToolInfo;
import org.springframework.ai.tool.annotation.Tool;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.DatasourceConfig;
import com.winning.ihs.agentrt.base.mapper.MapperHolder;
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
 * DB query tool — mirrors TS agent/tools/agent/DbQueryTool.ts 1:1.
 */
public class DbQueryTool {

    private static final String PROMPT_EN =
            "Execute a read-only SQL query against a SQL Server datasource and return the result set as JSON.\n\n" +
            "- Takes a SQL query string, optional datasource name, and optional timeout (default 30 seconds, max 120 seconds)\n" +
            "- If datasource is omitted, uses the first available datasource\n" +
            "- Executes SELECT queries only; DML is rejected\n" +
            "- Returns JSON array where each element is a row object\n" +
            "- Results are capped at 5000 rows\n" +
            "- Supports multiple datasources with purpose descriptions";
    private static final String PROMPT_ZH =
            "对 SQL Server 数据源执行只读 SQL 查询，以 JSON 格式返回结果集。\n\n" +
            "- 接收 SQL 查询字符串、可选数据源名称和可选超时时间（默认30秒，最大120秒）\n" +
            "- 如果未指定数据源，使用第一个可用数据源\n" +
            "- 仅执行 SELECT 查询；DML 语句会被拒绝\n" +
            "- 返回 JSON 数组，每个元素是一个行对象\n" +
            "- 结果上限为 5000 行\n" +
            "- 支持多个数据源，附带用途描述";
    public static String prompt() {
        return "zh".equals(AgentRTProp.INSTANCE.getLanguage()) ? PROMPT_ZH : PROMPT_EN;
    }

    /** Check if DB configuration is available — mirrors TS DbQueryTool.hasConfig. */
    public static boolean hasConfig() {
        return DbConfigLoader.hasConfig();
    }

    public DbQueryTool() { INSTANCE = this; }
    public static volatile DbQueryTool INSTANCE; // 单例实例
    private static final Logger log = LoggerFactory.getLogger(DbQueryTool.class); // 日志器
    public static final String TOOL_ID = "db_query"; // 工具 ID
    private static final int MAX_ROWS = 5000; // 最大返回行数
    private static final int DEFAULT_TIMEOUT = 30; // 默认超时秒数
    private static final int MAX_TIMEOUT = 120; // 最大超时秒数
    /** 禁止的 SQL 关键词正则 — 只允许 SELECT 查询 */
    private static final Pattern FORBIDDEN_PATTERN = Pattern.compile(
            "^\\s*(INSERT|UPDATE|DELETE|DROP|ALTER|CREATE|TRUNCATE|EXEC|EXECUTE|GRANT|REVOKE|DENY|MERGE|REPLACE)\\b",
            Pattern.CASE_INSENSITIVE);

    @Tool(name = "db_query", description = "Execute a read-only SQL query against the database (SELECT only)")
    public Map<String, Object> execute(
            @ToolParam(description = "The SQL SELECT query to execute") String sql,
            @ToolParam(description = "Query timeout in seconds, 1-120, default 30", required = false) Integer timeoutSeconds,
            @ToolParam(description = "Named datasource from configuration. Omit for default database.", required = false) String datasource) {
        log.info("=== Tool call: db_query === datasource={}, timeout={}", datasource != null ? datasource : "default", timeoutSeconds);
        if (sql == null || sql.isBlank()) return Map.of("error", "SQL query is required");
        String cleanSql = stripComments(sql).trim();
        if (FORBIDDEN_PATTERN.matcher(cleanSql).find()) {
            return Map.of("error", "Only SELECT queries are allowed. "
                    + "INSERT, UPDATE, DELETE, DROP, ALTER, CREATE, TRUNCATE, EXEC, GRANT, REVOKE, DENY, MERGE are forbidden.");
        }
        if (!DbConfigLoader.hasConfig()) {
            return Map.of("error", "db_query is disabled: no valid datasource found in bundle db_connection.yaml");
        }
        DataSource ds;
        String dsName = datasource != null ? datasource : "default";
        if (datasource != null && !datasource.isBlank()) {
            DatasourceConfig dsConfig = AgentRTProp.INSTANCE.getDatasources().get(datasource);
            if (dsConfig == null) {
                List<String> available = new ArrayList<>(AgentRTProp.INSTANCE.getDatasources().keySet());
                return Map.of("error", "Datasource \"" + datasource + "\" not found. Available: " + available);
            }
            ds = DbConnectionPool.getOrCreatePool(datasource, dsConfig);
        } else {
            ds = MapperHolder.INSTANCE.getDataSource();
        }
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
                metadata.put("truncated", truncated);
                return Map.of(
                        "title", "Query result: " + rowCount + " row(s)" + (truncated ? " (truncated at " + MAX_ROWS + ")" : ""),
                        "metadata", metadata, "output", json.toString());
            }
        } catch (Exception e) {
            log.error("db_query error: {}", e.getMessage());
            return Map.of("error", "Query execution failed: " + e.getMessage(), "output", "Error: " + e.getMessage());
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
                    "datasource": { "type": "string", "description": "Named datasource from configuration. Omit for default database." }
                  },
                  "required": ["sql"]
                }
                """, PROMPT_EN, PROMPT_ZH);
    }
}