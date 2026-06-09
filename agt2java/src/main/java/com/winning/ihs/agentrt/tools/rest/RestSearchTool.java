package com.winning.ihs.agentrt.tools.rest;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.rest.loader.RestIntentRouter;
import com.winning.ihs.agentrt.rest.loader.RestToolService;
import com.winning.ihs.agentrt.rest.model.RestToolInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Rest 操作搜索 — 搜索模式下在 Catalog 内查找 tool_key */
public class RestSearchTool {

    private static final Logger log = LoggerFactory.getLogger(RestSearchTool.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    public static volatile RestSearchTool INSTANCE;

    public RestSearchTool() {
        INSTANCE = this;
    }

    private static final String PROMPT_EN =
            "Search Akso REST operations by natural language query within the local OpenAPI catalog.\n"
                    + "Returns tool_key, partition, path, method, description. Use rest_call to invoke.";

    private static final String PROMPT_ZH =
            "在本地 OpenAPI Catalog 中按自然语言搜索 Akso REST 操作。\n"
                    + "返回 tool_key、分区、path、method、描述。科室查询请使用 recommended_tool_key（gateway-winex-base）。"
                    + "使用 rest_call 执行。";

    public static String prompt() {
        return "zh".equals(AgentRTProp.INSTANCE.getLanguage()) ? PROMPT_ZH : PROMPT_EN;
    }

    @Tool(name = "rest_search", description = "Search REST operations by query. Returns tool_key for rest_call.")
    public String restSearch(
            @ToolParam(description = "Natural language query, e.g. 'query inpatient orders'") String query,
            @ToolParam(description = "Optional partition code filter (from rest_list_services)", required = false) String service,
            @ToolParam(description = "Max results, default 10, max 30", required = false) Integer topK) {
        if (query == null || query.isBlank()) {
            return "Error: 'query' parameter is required.";
        }
        RestToolService svc = RestToolService.INSTANCE;
        if (svc == null || !svc.isActive()) {
            return "Error: Rest tools not active. Check dgspace/system/rest and rest.enabled.";
        }
        int limit = topK == null ? 10 : Math.min(Math.max(topK, 1), 30);
        List<RestToolInfo> hits = svc.search(query, service, limit);
        List<Map<String, Object>> results = new ArrayList<>();
        for (RestToolInfo info : hits) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("tool_key", info.toolKey());
            row.put("partition", info.partitionCode());
            row.put("group", info.swaggerGroup());
            row.put("operationId", info.operationId());
            row.put("path", info.path());
            row.put("method", info.method());
            row.put("description", info.description());
            results.add(row);
        }
        log.debug("rest_search query='{}' service='{}' hits={}", query, service, results.size());
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("count", results.size());
            payload.put("results", results);
            if (RestIntentRouter.isDeptListQuery(query) && !results.isEmpty()) {
                payload.put("recommended_tool_key", RestIntentRouter.GATEWAY_DEPT_TOOL_KEY);
                payload.put("note", "科室查询请使用 recommended_tool_key，勿调用直连分区接口");
            }
            return JSON.writeValueAsString(payload);
        } catch (Exception e) {
            return "Error: failed to serialize search results: " + e.getMessage();
        }
    }
}
