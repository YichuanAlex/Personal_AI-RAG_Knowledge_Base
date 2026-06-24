package com.winning.ihs.agentrt.tools.db;

import com.winning.ihs.agentrt.tools.base.ToolInfo;
import com.winning.ihs.agentrt.tools.base.ToolScope;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.LinkedHashMap;
import java.util.Map;

/** 数据源连接状态 — 对标 mcp_status / rest_status */
public class DbStatusTool extends DbTool {

    public static final String TOOL_ID = "db_status";
    public static volatile DbStatusTool INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(DbStatusTool.class);

    private static final String PROMPT_EN =
            "Get database datasource connection status, latency, and current session selection.\n"
                    + "Use refresh=true for live probe. Use when user asks if DB is connected or before retrying failed SQL.";

    private static final String PROMPT_ZH =
            "查看数据源连接状态、延迟与会话选中数据源。\n"
                    + "需要实时探测时传 refresh=true。用户问数据库是否连通或 SQL 失败重试前使用。";

    public DbStatusTool() {
        INSTANCE = this;
    }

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
        return infoFromPrompts(null, PROMPT_EN, PROMPT_ZH);
    }


    @Tool(name = "db_status", description = "Get database datasource connection status and latency")
    public Map<String, Object> dbStatus(
            @ToolParam(description = "Optional single datasource name", required = false) String datasource,
            @ToolParam(description = "Skip cache and probe live when true", required = false) Boolean refresh) {
        log.info("=== Tool call: db_status === datasource={}, refresh={}", datasource, refresh);
        DbScopeResult scope = DbToolSupport.requireScope();
        if (!scope.hasAny()) {
            return DbToolSupport.error(DbToolSupport.isZh()
                    ? "db_status 不可用：无有效数据源配置"
                    : "db_status disabled: no datasource configured");
        }
        if (datasource != null && !datasource.isBlank() && !scope.datasources().containsKey(datasource.trim())) {
            return DbToolSupport.error(DbToolSupport.datasourceNotFound(datasource.trim(), scope));
        }
        boolean doRefresh = Boolean.TRUE.equals(refresh);
        Map<String, Object> payload = DbHealthService.buildStatusPayload(scope,
                datasource != null && !datasource.isBlank() ? datasource.trim() : null, doRefresh);
        boolean zh = DbToolSupport.isZh();
        StringBuilder out = new StringBuilder();
        out.append(zh ? "当前数据源: " : "Current: ").append(payload.get("current")).append("\n");
        @SuppressWarnings("unchecked")
        var items = (java.util.List<Map<String, Object>>) payload.get("datasources");
        for (Map<String, Object> item : items) {
            out.append("- ").append(item.get("name")).append(" (").append(item.get("dialect")).append(")")
                    .append(" | ").append(item.get("status"));
            if (item.get("latency_ms") != null) {
                out.append(" | ").append(item.get("latency_ms")).append("ms");
            }
            if (Boolean.TRUE.equals(item.get("selected"))) {
                out.append(zh ? " | 已选中" : " | selected");
            }
            if (item.get("error") != null) {
                out.append("\n  error: ").append(item.get("error"));
            }
            out.append("\n");
        }
        Map<String, Object> meta = new LinkedHashMap<>(payload);
        return DbToolSupport.ok(zh ? "数据库状态" : "Database status", meta, out.toString());
    }
}
