package com.winning.ihs.agentrt.tools.db;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.DatasourceConfig;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Schema 发现层 — 域/表索引与跨域搜表 */
public class DbSchemaTool {

    public static final String TOOL_ID = "db_schema";
    public static volatile DbSchemaTool INSTANCE;

    private static final int DEFAULT_TOP_K = 10;
    private static final int MAX_TOP_K = 30;

    private static final String PROMPT_EN =
            "Discover database schema catalog: datasources, domains, tables, and keyword search.\n"
                    + "Use search_tables when unsure of table name. Use db_help(table=...) for field details, db_query for SQL.";

    private static final String PROMPT_ZH =
            "发现数据库表结构索引：数据源、域、表列表与关键词搜表。\n"
                    + "不确定表名时用 search_tables；字段详情用 db_help(table=...)；执行 SQL 用 db_query。";

    public DbSchemaTool() {
        INSTANCE = this;
    }

    public static String prompt() {
        return DbToolSupport.isZh() ? PROMPT_ZH : PROMPT_EN;
    }

    public static boolean hasSchemaCatalog() {
        if (!DbQueryTool.hasConfig()) {
            return false;
        }
        DbScopeResult scope = DbScopeResolver.resolve(null);
        return SchemaPathResolver.hasAnySchemaFiles(scope);
    }

    @Tool(name = "db_schema", description = "Discover DB schema: datasources, domains, tables, search_tables")
    public Map<String, Object> dbSchema(
            @ToolParam(description = "Action: datasources, domains, tables, search_tables") String action,
            @ToolParam(description = "Datasource name; omit for session default", required = false) String datasource,
            @ToolParam(description = "Domain name (required for tables action)", required = false) String domain,
            @ToolParam(description = "Search query (required for search_tables)", required = false) String query,
            @ToolParam(description = "Max results for search_tables, default 10, max 30", required = false) Integer topK) {
        DbScopeResult scope = DbToolSupport.requireScope();
        if (!scope.hasAny()) {
            return DbToolSupport.error(DbToolSupport.isZh()
                    ? "db_schema 不可用：当前 scope 无有效数据源"
                    : "db_schema disabled: no datasource in scope");
        }
        if (action == null || action.isBlank()) {
            return DbToolSupport.error("action is required: datasources, domains, tables, search_tables");
        }
        String act = action.trim().toLowerCase();
        return switch (act) {
            case "datasources" -> datasources(scope);
            case "domains" -> domains(scope, datasource);
            case "tables" -> tables(scope, datasource, domain);
            case "search_tables" -> searchTables(scope, datasource, query, topK);
            default -> DbToolSupport.error("Unknown action: " + action);
        };
    }

    private Map<String, Object> datasources(DbScopeResult scope) {
        SchemaIndex index = SchemaIndex.Cache.getOrBuild(scope);
        boolean zh = DbToolSupport.isZh();
        StringBuilder out = new StringBuilder();
        if (zh) {
            out.append("可用数据源：\n");
        } else {
            out.append("Available datasources:\n");
        }
        for (String name : scope.datasources().keySet()) {
            DatasourceConfig cfg = scope.datasources().get(name);
            DbDialect.Type dialect = DbDialect.detect(cfg);
            int domains = index.domainCount(name);
            int tables = index.tableCount(name);
            boolean selected = name.equals(scope.effectiveName());
            String health = DbHealthService.cachedBadge(name);
            out.append("- ").append(name)
                    .append(" (").append(DbDialect.label(dialect)).append(")")
                    .append(" | ").append(zh ? "域" : "domains").append("=").append(domains)
                    .append(", ").append(zh ? "表" : "tables").append("=").append(tables)
                    .append(" | ").append(health);
            if (selected) {
                out.append(" | ").append(zh ? "会话已选中" : "session selected");
            }
            out.append("\n  sql_hint: ").append(DbDialect.sqlHint(dialect, zh)).append("\n");
        }
        out.append("\n").append(zh ? "当前会话数据源: " : "Current session datasource: ")
                .append(scope.effectiveName()).append("\n");
        out.append(zh
                ? "下一步: db_schema(action=search_tables, query=\"关键词\") 或 db_help(table=表名)"
                : "Next: db_schema(action=search_tables, query=\"...\") or db_help(table=...)");
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("action", "datasources");
        meta.put("current", scope.effectiveName());
        return DbToolSupport.ok(zh ? "数据源列表" : "Datasources", meta, out.toString());
    }

    private Map<String, Object> domains(DbScopeResult scope, String explicitDs) {
        String dsName = resolveDs(scope, explicitDs);
        if (dsName == null) {
            return DbToolSupport.error(explicitDs != null && !explicitDs.isBlank()
                    ? DbToolSupport.datasourceNotFound(explicitDs.trim(), scope)
                    : (DbToolSupport.isZh() ? "无可用数据源" : "No datasource available"));
        }
        SchemaIndex index = SchemaIndex.Cache.getOrBuild(scope);
        boolean zh = DbToolSupport.isZh();
        StringBuilder out = new StringBuilder();
        out.append(zh ? "数据源 " : "Datasource ").append(dsName).append(zh ? " 的域：" : " domains:\n");
        for (String d : index.listDomains(dsName)) {
            out.append("- ").append(d).append(" (").append(index.listTables(dsName, d).size())
                    .append(zh ? " 表" : " tables").append(")\n");
        }
        Map<String, Object> meta = Map.of("action", "domains", "datasource", dsName);
        return DbToolSupport.ok(zh ? "域列表" : "Domains", meta, out.toString());
    }

    private Map<String, Object> tables(DbScopeResult scope, String explicitDs, String domain) {
        if (domain == null || domain.isBlank()) {
            return DbToolSupport.error("domain is required for action=tables");
        }
        String dsName = resolveDs(scope, explicitDs);
        if (dsName == null) {
            return DbToolSupport.error(DbToolSupport.datasourceNotFound(
                    explicitDs != null ? explicitDs.trim() : "", scope));
        }
        SchemaIndex index = SchemaIndex.Cache.getOrBuild(scope);
        List<SchemaIndex.TableEntry> tables = index.listTables(dsName, domain.trim());
        boolean zh = DbToolSupport.isZh();
        StringBuilder out = new StringBuilder();
        out.append(domain.trim()).append(" / ").append(dsName).append(":\n");
        for (SchemaIndex.TableEntry t : tables) {
            out.append("- ").append(t.tableName()).append(" (").append(t.description()).append(")\n");
        }
        Map<String, Object> meta = Map.of("action", "tables", "datasource", dsName, "domain", domain.trim());
        return DbToolSupport.ok(zh ? "表列表" : "Tables", meta, out.toString());
    }

    private Map<String, Object> searchTables(DbScopeResult scope, String explicitDs, String query, Integer topK) {
        if (query == null || query.isBlank()) {
            return DbToolSupport.error("query is required for action=search_tables");
        }
        String dsName = explicitDs != null && !explicitDs.isBlank() ? explicitDs.trim() : null;
        if (dsName != null && !scope.datasources().containsKey(dsName)) {
            return DbToolSupport.error(DbToolSupport.datasourceNotFound(dsName, scope));
        }
        int limit = topK != null ? Math.min(Math.max(topK, 1), MAX_TOP_K) : DEFAULT_TOP_K;
        SchemaIndex index = SchemaIndex.Cache.getOrBuild(scope);
        List<SchemaIndex.SearchHit> hits = index.search(dsName, query.trim(), limit);
        boolean zh = DbToolSupport.isZh();
        StringBuilder out = new StringBuilder();
        out.append(zh ? "搜表结果 \"" : "Search results for \"").append(query.trim()).append("\":\n");
        if (hits.isEmpty()) {
            out.append(zh ? "（无匹配）" : "(no matches)");
        }
        for (SchemaIndex.SearchHit hit : hits) {
            SchemaIndex.TableEntry e = hit.entry();
            out.append("- ").append(e.tableName()).append(" (").append(e.description()).append(")")
                    .append(" | ").append(zh ? "域" : "domain").append("=").append(e.domain())
                    .append(", ").append(zh ? "数据源" : "datasource").append("=").append(e.datasource())
                    .append("\n");
        }
        out.append(zh ? "\n下一步: db_help(table=表名)" : "\nNext: db_help(table=...)");
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("action", "search_tables");
        meta.put("query", query.trim());
        meta.put("count", hits.size());
        if (dsName != null) {
            meta.put("datasource", dsName);
        }
        return DbToolSupport.ok(zh ? "搜表" : "Search tables", meta, out.toString());
    }

    private static String resolveDs(DbScopeResult scope, String explicit) {
        if (explicit != null && !explicit.isBlank()) {
            String name = explicit.trim();
            return scope.datasources().containsKey(name) ? name : null;
        }
        return scope.resolveName(null);
    }
}
