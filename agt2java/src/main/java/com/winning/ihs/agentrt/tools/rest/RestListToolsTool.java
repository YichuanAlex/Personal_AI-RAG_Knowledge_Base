package com.winning.ihs.agentrt.tools.rest;

import com.winning.ihs.agentrt.tools.base.ToolInfo;
import com.winning.ihs.agentrt.tools.base.ToolScope;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.rest.loader.RestToolService;
import com.winning.ihs.agentrt.rest.loader.SessionRestAuthGate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 按 REST 分区列举接口 — 配合 {@code <rest_inventory>} 使用。 */
public class RestListToolsTool extends RestBridgeTool {

    private static final Logger log = LoggerFactory.getLogger(RestListToolsTool.class);

    public static volatile RestListToolsTool INSTANCE;

    public RestListToolsTool() {
        INSTANCE = this;
    }

    private static final String PROMPT_EN =
            "List REST operations for one partition (from <rest_inventory>).\n"
                    + "Use when the user asks how many REST APIs a partition has, or wants operation names listed.\n"
                    + "Parameters: partition (required), page (optional, default 1), page_size (optional, default 50, max 100).";

    private static final String PROMPT_ZH =
            "列举指定 REST 分区的接口（partition 填 <rest_inventory> 中的分区 code）。\n"
                    + "当用户问某分区有多少 REST 接口、要列出 tool_key/接口名时使用。\n"
                    + "参数：partition（必填）、page（可选，默认 1）、page_size（可选，默认 50，最大 100）。";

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


    @Tool(name = "rest_list_tools", description = "List REST operations for one partition, paginated")
    public Map<String, Object> restListTools(
            @ToolParam(description = "REST partition code from <rest_inventory>") String partition,
            @ToolParam(description = "Page number (1-based), default 1", required = false) Integer page,
            @ToolParam(description = "Page size, default 50, max 100", required = false) Integer page_size) {

        log.info("=== Tool call: rest_list_tools partition={} page={} page_size={} ===", partition, page, page_size);

        if (!SessionRestAuthGate.isRestAvailableForCurrentSession()) {
            return error(503, AgentRTProp.INSTANCE.isZh()
                    ? "Error: REST 未就绪（需登录并选择 REST 连接器）。"
                    : "Error: REST not available (login and REST connector required).");
        }
        RestToolService svc = RestToolService.INSTANCE;
        if (svc == null || !svc.isActive()) {
            return error(503, "Error: RestToolService not active.");
        }
        if (partition == null || partition.isBlank()) {
            return error(400, AgentRTProp.INSTANCE.isZh()
                    ? "Error: 'partition' 必填。可用分区见 <rest_inventory>。"
                    : "Error: 'partition' is required. See <rest_inventory> for partition codes.");
        }

        Map<String, Object> pageResult = svc.listToolsForPartition(partition.trim(), page, page_size);
        if (pageResult.containsKey("error")) {
            return error((int) pageResult.getOrDefault("code", 404), (String) pageResult.get("error"));
        }
        return pageResult;
    }

    private static Map<String, Object> error(int code, String message) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", code);
        body.put("message", message);
        body.put("tools", List.of());
        return body;
    }
}
