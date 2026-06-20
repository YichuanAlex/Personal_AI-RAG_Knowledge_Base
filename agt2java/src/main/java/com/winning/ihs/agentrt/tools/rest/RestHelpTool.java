package com.winning.ihs.agentrt.tools.rest;

import com.winning.ihs.agentrt.tools.base.ToolInfo;
import com.winning.ihs.agentrt.tools.base.ToolScope;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.rest.loader.RestToolService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

/** Rest 操作帮助 — 按需返回 path、参数提示，降低 search 结果 token 消耗 */
public class RestHelpTool extends RestBridgeTool {

    private static final Logger log = LoggerFactory.getLogger(RestHelpTool.class);

    public static volatile RestHelpTool INSTANCE;

    public RestHelpTool() {
        INSTANCE = this;
    }

    private static final String PROMPT_EN =
            "Get detailed help for a REST operation by tool_key: method, path, path params, argument hints.\n"
                    + "Use after tool_search and before rest_call when parameters are unclear.";

    private static final String PROMPT_ZH =
            "按 tool_key 获取 REST 操作详情：method、path、路径参数、arguments 提示。\n"
                    + "在 tool_search 之后、rest_call 之前参数不清楚时使用。";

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


    @Tool(name = "rest_help", description = "Get REST operation help (path, params, argument hints) by tool_key from tool_search")
    public String restHelp(
            @ToolParam(description = "tool_key from tool_search") String tool_key) {
        log.debug("rest_help tool_key={}", tool_key);
        if (tool_key == null || tool_key.isBlank()) {
            return "Error: 'tool_key' parameter is required.";
        }
        RestToolService svc = RestToolService.INSTANCE;
        if (svc == null || !svc.isActive()) {
            return "Error: Rest tools not active.";
        }
        return svc.help(tool_key);
    }
}
