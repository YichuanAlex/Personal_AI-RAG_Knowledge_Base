package com.winning.ihs.agentrt.tools.cli;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.asset.agent.Agent;
import com.winning.ihs.agentrt.asset.group.EffectiveAgentResolver;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.policy.AgentResourceAllow;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.tools.base.ContextHolder;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.Map;

/**
 * CLI 工具调用桥 — 搜索模式下通过 tool_key 执行或拉取 --help。
 */
public class CliToolBridgeTool {

    private static final Logger log = LoggerFactory.getLogger(CliToolBridgeTool.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    public static volatile CliToolBridgeTool INSTANCE;

    @PostConstruct
    public void init() {
        INSTANCE = this;
    }

    private static final String PROMPT_EN =
            "Invoke a CLI tool from tool_search results. mode=run executes with JSON arguments; "
                    + "mode=help fetches entryPoint --help (or run <code> --help).";
    private static final String PROMPT_ZH =
            "调用 tool_search 发现的 CLI 工具。mode=run 传入 arguments 执行；mode=help 拉取 --help 用法。";

    public static String prompt() {
        return "zh".equals(AgentRTProp.INSTANCE.getLanguage()) ? PROMPT_ZH : PROMPT_EN;
    }

    @Tool(name = "cli_tool", description = "Call a CLI tool by tool_key (from tool_search). mode=run|help.")
    public String cliTool(
            @ToolParam(description = "expose_as / tool_key, e.g. mail_read_email") String tool_key,
            @ToolParam(description = "run or help", required = false) String mode,
            @ToolParam(description = "JSON arguments for mode=run, default {}", required = false) String arguments) {

        if (tool_key == null || tool_key.isBlank()) {
            return "Error: tool_key is required.";
        }
        if (CliToolService.INSTANCE == null) {
            return "Error: CliToolService not initialized.";
        }
        if (CliToolService.INSTANCE.findByExposeAs(tool_key).isEmpty()) {
            return "Error: CLI tool '" + tool_key + "' not found. Use tool_search first.";
        }
        AgentInfo agent = resolveCurrentAgent();
        if (agent != null && AgentResourceAllow.hasToolPolicy(agent)
                && !AgentResourceAllow.isCallableTool(agent, tool_key)) {
            return "Error: agent policy denies CLI tool '" + tool_key + "'.";
        }

        String m = mode == null || mode.isBlank() ? "run" : mode.trim().toLowerCase();
        if ("help".equals(m)) {
            String help = CliToolService.INSTANCE.help(tool_key, true);
            log.debug("cli_tool help for {}", tool_key);
            return help;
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
        String result = CliToolService.INSTANCE.execute(tool_key, args);
        log.info("cli_tool run {}", tool_key);
        return result;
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
