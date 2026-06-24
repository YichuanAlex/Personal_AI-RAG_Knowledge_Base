package com.winning.ihs.agentrt.tools.mcp;

import com.winning.ihs.agentrt.tools.base.ToolInfo;

import com.winning.ihs.agentrt.chat.tools.McpAgentScope;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import com.winning.ihs.agentrt.core.mcpsdk.McpToolInfo;
import com.winning.ihs.agentrt.tools.srch.ToolFamilyRoutingHints;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

/** MCP 工具帮助 — 按需返回 inputSchema、required、exampleArguments */
public class McpHelpTool extends McpBridgeTool {

    private static final Logger log = LoggerFactory.getLogger(McpHelpTool.class);

    private static final String PROMPT_EN =
            "Get detailed help for an MCP tool by tool_key: description, inputSchema, required fields, exampleArguments.\n"
                    + "REQUIRED before mcp_call: run mcp_help for the same tool_key after tool_search.";

    private static final String PROMPT_ZH =
            "按 tool_key 获取 MCP 工具详情：description、inputSchema、必填项、exampleArguments。\n"
                    + "mcp_call 前必须先对同一 tool_key 调用本工具（tool_search → mcp_help → mcp_call）。";

    @Deprecated
    public static String prompt() {
        return legacyPrompt(PROMPT_EN, PROMPT_ZH);
    }

    @Override
    public ToolInfo info() {
        return infoFromPrompts(null, PROMPT_EN, PROMPT_ZH);
    }


    @Tool(name = "mcp_help", description = "Get MCP tool help (inputSchema, required, exampleArguments) by tool_key from tool_search")
    public String mcpHelp(
            @ToolParam(description = "tool_key from tool_search") String tool_key) {
        log.debug("mcp_help tool_key={}", tool_key);
        if (tool_key == null || tool_key.isBlank()) {
            return "Error: 'tool_key' parameter is required.";
        }
        String restMisroute = ToolFamilyRoutingHints.restMisrouteFromMcp(
                tool_key, AgentRTProp.INSTANCE.isZh());
        if (restMisroute != null) {
            return restMisroute;
        }
        if (McpClientService.INSTANCE == null) {
            return "Error: MCP client service not initialized.";
        }
        AgentInfo agent = McpAgentScope.resolveCurrentAgent();
        McpToolInfo matched = McpClientService.INSTANCE.findTool(tool_key).orElse(null);
        if (matched == null) {
            return "Error: MCP tool '" + tool_key + "' not found. Use tool_search first.";
        }
        if (!McpAgentScope.isToolAllowed(agent, matched)) {
            return McpAgentScope.deniedToolMessage(agent, tool_key, matched.clientName());
        }
        String help = McpClientService.INSTANCE.help(tool_key);
        McpHelpGate.recordHelp(tool_key);
        return help;
    }
}
