package com.winning.ihs.agentrt.tools.rest;

import com.winning.ihs.agentrt.tools.base.ToolInfo;
import com.winning.ihs.agentrt.tools.base.ToolScope;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.rest.loader.RestToolService;
import com.winning.ihs.agentrt.rest.sync.RestCatalogSyncService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Rest 状态查询 — Catalog 分区数、可调用 endpoint、已索引操作数 */
public class RestStatusTool extends RestBridgeTool {

    private static final Logger log = LoggerFactory.getLogger(RestStatusTool.class);

    public static volatile RestStatusTool INSTANCE;

    public RestStatusTool() {
        INSTANCE = this;
    }

    private static final String PROMPT_EN =
            "Get Akso REST catalog status: partition count, callable endpoints, indexed operations, and search threshold.\n"
                    + "Use when the user asks about available microservices, REST API coverage, or rest tool mode.";

    private static final String PROMPT_ZH =
            "获取 Akso REST Catalog 状态：分区数、可调用 endpoint、已索引操作数及搜索模式阈值。\n"
                    + "当用户询问可用微服务、REST 接口覆盖或 Rest 工具模式时使用。";

    @Deprecated
    public static String prompt() {
        return legacyPrompt(PROMPT_EN, PROMPT_ZH);
    }


    @Override
    public boolean isRegistered(ToolScope scope) {
        return AgentRTProp.INSTANCE.getRest().isEnabled();
    }

    @Override
    public ToolInfo info() {
        return infoFromPrompts(null, PROMPT_EN, PROMPT_ZH);
    }


    @Tool(name = "rest_status", description = "Get REST catalog status: partitions, callable endpoints, indexed operations")
    public Map<String, Object> restStatus() {
        log.info("=== Tool call: rest_status ===");
        RestToolService svc = RestToolService.INSTANCE;
        AgentRTProp props = AgentRTProp.INSTANCE;
        if (svc == null) {
            return Map.of("code", 503, "active", false, "message", "RestToolService not initialized");
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", 200);
        body.put("active", svc.isActive());
        body.put("catalogPresent", svc.isCatalogPresent());
        body.put("enabled", props.isRestEnabled());
        body.put("partitionCount", svc.getPartitionCount());
        body.put("callablePartitionCount", svc.listCallablePartitions().size());
        body.put("indexedOperationCount", svc.getEstimatedToolCount());
        body.put("searchThreshold", props.getRestSearchThreshold());
        body.put("searchMode", svc.getEstimatedToolCount() >= props.getRestSearchThreshold());
        if (props.getRest().getConsul().isConfigured()) {
            Map<String, Object> consul = new LinkedHashMap<>();
            consul.put("host", props.getRest().getConsul().getHost());
            consul.put("port", props.getRest().getConsul().getPort());
            consul.put("datacenter", props.getRest().getConsul().getDatacenter());
            body.put("consul", consul);
        }
        body.put("syncEnabled", RestCatalogSyncService.shouldSync(props));
        if (RestCatalogSyncService.INSTANCE != null) {
            body.put("lastSyncAt", RestCatalogSyncService.INSTANCE.getLastSyncAt());
            body.put("lastSyncMessage", RestCatalogSyncService.INSTANCE.getLastSyncMessage());
        }
        return body;
    }
}
