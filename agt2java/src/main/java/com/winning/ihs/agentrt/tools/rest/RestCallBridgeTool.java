package com.winning.ihs.agentrt.tools.rest;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.asset.agent.Agent;
import com.winning.ihs.agentrt.asset.group.EffectiveAgentResolver;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.policy.AgentResourceAllow;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.rest.loader.RestToolService;
import com.winning.ihs.agentrt.tools.base.ToolInfo;
import com.winning.ihs.agentrt.tools.base.ToolScope;
import com.winning.ihs.agentrt.tools.base.ContextHolder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.Map;

/** Rest 调用桥 — 搜索模式下通过 tool_key 执行 HTTP REST 操作 */
public class RestCallBridgeTool extends RestBridgeTool {

    private static final Logger log = LoggerFactory.getLogger(RestCallBridgeTool.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    public static volatile RestCallBridgeTool INSTANCE;

    public RestCallBridgeTool() {
        INSTANCE = this;
    }

    private static final String PROMPT_EN =
            "Invoke a REST operation discovered via tool_search. Pass tool_key and JSON arguments.\n"
                    + "Arguments are routed by Swagger param location: path -> URL, query -> ?params, "
                    + "header -> HTTP headers, body/inputDTO -> request body. Use rest_help for examples.";

    private static final String PROMPT_ZH =
            "调用 tool_search 发现的 REST 操作。传入 tool_key 与 JSON arguments。\n"
                    + "科室/医生查询：必须使用 tool_search 返回的 gateway-winex-base 分区 tool_key，"
                    + "禁止调用直连分区(172.16.9.x)的科室接口。\n"
                    + "arguments 按 Swagger 参数位置分流：path 替换路径，query 进查询串，header 进请求头，"
                    + "body/inputDTO 作为请求体。不清楚时先用 rest_help 查看 exampleArguments。";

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


    @Tool(name = "rest_call", description = "Call a REST operation by tool_key (from tool_search) with JSON arguments routed by param in (path/query/header/body)")
    public String restCall(
            @ToolParam(description = "tool_key from tool_search, format {partition}__{group}__{operationId}") String tool_key,
            @ToolParam(description = "JSON arguments: path/query/header/body keys per rest_help; default {}", required = false) String arguments) {

        if (tool_key == null || tool_key.isBlank()) {
            return "Error: 'tool_key' parameter is required. Use the key from tool_search results.";
        }
        RestToolService svc = RestToolService.INSTANCE;
        if (svc == null || !svc.isActive()) {
            return "Error: Rest tools not active.";
        }
        if (svc.findTool(tool_key).isEmpty()) {
            return "Error: Rest tool '" + tool_key + "' not found. Use tool_search first.";
        }
        AgentInfo agent = resolveCurrentAgent();
        if (agent != null && AgentResourceAllow.hasToolPolicy(agent)
                && !AgentResourceAllow.isCallableTool(agent, tool_key)) {
            return "Error: agent policy denies REST tool '" + tool_key + "'.";
        }

        Map<String, Object> args;
        try {
            if (arguments == null || arguments.isBlank()) {
                args = Map.of();
            } else {
                args = JSON.readValue(arguments, new TypeReference<Map<String, Object>>() {});
            }
        } catch (Exception e) {
            return "Error: invalid arguments JSON: " + e.getMessage();
        }
        log.info("rest_call {}", tool_key);
        return svc.callTool(tool_key, args);
    }

    private static AgentInfo resolveCurrentAgent() {
        String agentName = ContextHolder.getAgentName();
        if (agentName == null || agentName.isBlank()) {
            return null;
        }
        Agent runtime = EffectiveAgentResolver.resolveRuntime(agentName);
        return runtime != null ? runtime.info() : null;
    }
}
