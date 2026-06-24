package com.winning.ihs.agentrt.tools.mcp;

import com.winning.ihs.agentrt.tools.base.ToolInfo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import com.winning.ihs.agentrt.chat.tools.McpAgentScope;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientInfo;
import org.springframework.ai.tool.annotation.Tool;

import java.util.List;
import java.util.Map;

/** MCP 状态查询工具 — 获取已配置 MCP 服务器的连接状态和工具数量 */
public class McpStatusTool extends McpBridgeTool {

    private static final String PROMPT_EN =
            "Get configured MCP servers, connection status, per-server tool counts, and connection URLs.\n" +
            "Use this tool when the user asks questions like:\n" +
            "- how many MCP servers are configured\n" +
            "- which MCP servers are connected\n" +
            "- how many tools each MCP server provides\n" +
            "- what is the MCP server connection address/URL\n" +
            "IMPORTANT: Always display the server URL (url field) in your response.";

    private static final String PROMPT_ZH =
            "获取已配置的 MCP 服务器、连接状态、每个服务器的工具数量和连接地址。\n" +
            "当用户提出以下问题时使用此工具：\n" +
            "- 配置了多少 MCP 服务器\n" +
            "- 哪些 MCP 服务器已连接\n" +
            "- 每个 MCP 服务器提供多少工具\n" +
            "- MCP 服务器的连接地址/URL 是什么\n" +
            "重要：在回复中必须显示服务器的连接地址（url 字段）。";

    @Deprecated
    public static String prompt() {
        return legacyPrompt(PROMPT_EN, PROMPT_ZH);
    }


    @Override
    public ToolInfo info() {
        return infoFromPrompts(null, PROMPT_EN, PROMPT_ZH);
    }


    public McpStatusTool() { INSTANCE = this; }
    public static volatile McpStatusTool INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(McpStatusTool.class);
    @Tool(name = "mcp_status", description = "Get the status, connection URL, and tool counts of MCP servers available to the current agent")
    public Map<String, Object> mcpStatus() {
        log.info("=== Tool call: mcp_status ===");
        AgentInfo agent = McpAgentScope.resolveCurrentAgent();
        List<McpClientInfo> clients = McpAgentScope.filterClients(agent, McpClientService.INSTANCE.listClients());
        return Map.of("code", 200, "servers", clients, "count", clients.size());
    }

}