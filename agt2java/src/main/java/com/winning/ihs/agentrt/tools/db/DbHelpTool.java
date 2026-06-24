package com.winning.ihs.agentrt.tools.db;

import com.winning.ihs.agentrt.tools.base.ToolInfo;
import com.winning.ihs.agentrt.tools.base.ToolScope;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 表结构详情 — 对标 rest_help / mcp_help */
public class DbHelpTool extends DbTool {

    public static final String TOOL_ID = "db_help";
    public static volatile DbHelpTool INSTANCE;

    private static final int TABLE_SLICE_CACHE_MAX = 200;
    private static final ConcurrentHashMap<String, String> TABLE_SLICE_CACHE = new ConcurrentHashMap<>();

    private static final String PROMPT_EN =
            "Get table schema details (columns, types, descriptions) before writing SQL.\n"
                    + "Use db_schema(search_tables) to locate table name first. Does not execute SQL — use db_query.";

    private static final String PROMPT_ZH =
            "获取表结构字段详情，供写 SQL 前查阅。\n"
                    + "先用 db_schema(search_tables) 定位表名。不执行 SQL，查数据用 db_query。";

    public DbHelpTool() {
        INSTANCE = this;
    }

    @Deprecated
    public static String prompt() {
        return legacyPrompt(PROMPT_EN, PROMPT_ZH);
    }


    @Override
    public boolean isRegistered(ToolScope scope) {
        return DbSchemaTool.hasSchemaCatalog();
    }

    @Override
    public ToolInfo info() {
        return infoFromPrompts(null, PROMPT_EN, PROMPT_ZH);
    }


    @Tool(name = "db_help", description = "Get table schema field details by table name")
    public Map<String, Object> dbHelp(
            @ToolParam(description = "Table name", required = false) String table,
            @ToolParam(description = "Datasource name; omit for session default", required = false) String datasource,
            @ToolParam(description = "Domain name for disambiguation", required = false) String domain) {
        DbScopeResult scope = DbToolSupport.requireScope();
        if (!scope.hasAny()) {
            return DbToolSupport.error(DbToolSupport.isZh()
                    ? "db_help 不可用：当前 scope 无有效数据源"
                    : "db_help disabled: no datasource in scope");
        }
        String dsName = DbToolSupport.resolveDatasourceOrError(scope, datasource);
        if (dsName == null) {
            if (datasource != null && !datasource.isBlank()) {
                return DbToolSupport.error(DbToolSupport.datasourceNotFound(datasource.trim(), scope));
            }
            return DbToolSupport.error(DbToolSupport.isZh() ? "无可用数据源" : "No datasource available");
        }

        boolean zh = DbToolSupport.isZh();

        if (table != null && !table.isBlank()) {
            return helpTable(scope, dsName, table.trim(), domain, zh);
        }
        if (domain != null && !domain.isBlank()) {
            return helpDomain(scope, dsName, domain.trim(), zh);
        }
        return DbToolSupport.error(zh ? "请提供 table 参数（推荐）或 domain 参数" : "Provide table (recommended) or domain");
    }

    private Map<String, Object> helpTable(DbScopeResult scope, String dsName, String table, String domain, boolean zh) {
        Path mdPath = SchemaPathResolver.findTablePath(scope, dsName, table, domain);
        SchemaIndex index = SchemaIndex.Cache.getOrBuild(scope);
        SchemaIndex.TableEntry entry = index.findTable(dsName, table);
        if (mdPath == null && entry != null) {
            mdPath = entry.mdPath();
        }
        if (mdPath == null) {
            List<SchemaIndex.TableEntry> any = index.search(dsName, table, 5).stream()
                    .map(SchemaIndex.SearchHit::entry).toList();
            if (any.size() > 1) {
                StringBuilder hint = new StringBuilder();
                hint.append(zh ? "表名 \"" + table + "\" 不唯一，请指定 domain：" : "Ambiguous table \"" + table + "\", specify domain:");
                for (SchemaIndex.TableEntry e : any) {
                    hint.append("\n- domain=").append(e.domain());
                }
                return DbToolSupport.error(hint.toString());
            }
            return DbToolSupport.error(zh ? "未找到表: " + table : "Table not found: " + table);
        }
        final Path resolvedMdPath = mdPath;
        final SchemaIndex.TableEntry resolvedEntry = entry;
        String cacheKey = resolvedMdPath.toString() + "::" + table.toUpperCase();
        String section = TABLE_SLICE_CACHE.computeIfAbsent(cacheKey,
                k -> SchemaMdParser.extractTableSection(resolvedMdPath, table));
        if (section == null || section.isBlank()) {
            return DbToolSupport.error(zh ? "MD 中无表段落: " + table : "No section in MD for table: " + table);
        }
        trimTableCache();
        String domainName = resolvedEntry != null ? resolvedEntry.domain()
                : SchemaPathResolver.resolveDomainFiles(scope, dsName).entrySet().stream()
                .filter(e -> e.getValue().equals(resolvedMdPath)).map(Map.Entry::getKey).findFirst().orElse("");
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("datasource", dsName);
        meta.put("table", table.toUpperCase());
        meta.put("domain", domainName);
        String title = zh ? "表结构: " + table : "Table schema: " + table;
        return DbToolSupport.ok(title, meta, section);
    }

    private Map<String, Object> helpDomain(DbScopeResult scope, String dsName, String domain, boolean zh) {
        Map<String, Path> domains = SchemaPathResolver.resolveDomainFiles(scope, dsName);
        Path mdPath = domains.get(domain);
        if (mdPath == null) {
            return DbToolSupport.error(zh ? "未找到域: " + domain : "Domain not found: " + domain);
        }
        String content = SchemaMdParser.readDomainContent(mdPath, true);
        Map<String, Object> meta = Map.of("datasource", dsName, "domain", domain);
        return DbToolSupport.ok(zh ? "域结构: " + domain : "Domain schema: " + domain, meta, content);
    }

    private static void trimTableCache() {
        if (TABLE_SLICE_CACHE.size() > TABLE_SLICE_CACHE_MAX) {
            TABLE_SLICE_CACHE.clear();
        }
    }
}
