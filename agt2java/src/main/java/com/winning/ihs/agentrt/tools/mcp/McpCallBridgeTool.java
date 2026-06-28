package com.winning.ihs.agentrt.tools.mcp;

import com.winning.ihs.agentrt.tools.base.ToolInfo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.chat.tools.McpAgentScope;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import com.winning.ihs.agentrt.core.mcpsdk.McpToolInfo;
import com.winning.ihs.agentrt.tools.srch.ToolFamilyRoutingHints;
import io.modelcontextprotocol.spec.McpSchema;
import jakarta.annotation.PostConstruct;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.Map;

/**
 * MCP 工具调用桥 — 搜索模式下 LLM 通过此工具真正调用 MCP 工具。
 * 工具列表中不含具体 MCP 函数（搜索模式下走 tool_search → mcp_call）。
 */
public class McpCallBridgeTool extends McpBridgeTool {

    private static final Logger log = LoggerFactory.getLogger(McpCallBridgeTool.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    public static volatile McpCallBridgeTool INSTANCE;

    @PostConstruct
    public void init() {
        INSTANCE = this;
    }

    private static final String PROMPT_EN =
            "Call an MCP tool discovered via tool_search. Pass the tool_key and arguments.\n"
                    + "Workflow: tool_search → mcp_help(same tool_key) → mcp_call. mcp_call is rejected without prior mcp_help.";

    private static final String PROMPT_ZH =
            "调用通过 tool_search 发现的 MCP 工具。传入 tool_key 和 arguments 来实际执行。\n"
                    + "流程：tool_search → mcp_help(同一 tool_key) → mcp_call；未先 mcp_help 将被拒绝。";

    @Deprecated
    public static String prompt() {
        return legacyPrompt(PROMPT_EN, PROMPT_ZH);
    }

    @Override
    public ToolInfo info() {
        return infoFromPrompts(null, PROMPT_EN, PROMPT_ZH);
    }


    @Tool(name = "mcp_call", description = "Call an MCP tool by its key (discovered via tool_search). Pass the tool_key and a JSON arguments string.")
    public String mcpCall(
            @ToolParam(description = "The tool key returned by tool_search, e.g. 'mdt_clinical_consultation_application_page'") String tool_key,
            @ToolParam(description = "JSON string of arguments for the tool, e.g. '{\"page\":1,\"size\":3}'. Can be empty string '{}' if no arguments needed.") String arguments) {

        if (tool_key == null || tool_key.isBlank()) {
            return "Error: 'tool_key' parameter is required. Use the tool key from tool_search results.";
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
            return "Error: MCP tool '" + tool_key + "' not found. Use tool_search to find available tools.";
        }
        if (!McpAgentScope.isToolAllowed(agent, matched)) {
            return McpAgentScope.deniedToolMessage(agent, tool_key, matched.clientName());
        }

        // 解析参数
        Map<String, Object> args;
        try {
            if (arguments == null || arguments.isBlank()) {
                args = Map.of();
            } else {
                args = JSON.readValue(arguments, new TypeReference<Map<String, Object>>() {});
            }
        } catch (Exception e) {
            return "Error: Failed to parse arguments JSON: " + e.getMessage()
                    + ". Arguments must be a valid JSON object string.";
        }

        if (!McpHelpGate.hasHelp(tool_key)) {
            // 若当前 agent 已将 mcp_help 加入 deny（说明 agent.md 已内联工具文档，
            // LLM 无需也无法调用 mcp_help），自动注册 tool_key 以跳过关卡
            if (agent != null && agent.getTools() != null
                    && agent.getTools().getDeny() != null
                    && agent.getTools().getDeny().contains("mcp_help")) {
                McpHelpGate.recordHelp(tool_key);
                log.debug("Auto-registered mcp_help gate for {} (mcp_help denied for agent {})",
                        tool_key, agent.getName());
            } else {
                return McpHelpGate.requireHelpMessage(tool_key, AgentRTProp.INSTANCE.isZh());
            }
        }

        String validationError = McpArgumentValidator.validate(matched, args);
        if (validationError != null) {
            return validationError;
        }

        // 调用 MCP 工具
        try {
            McpSchema.CallToolResult result = McpClientService.INSTANCE.callTool(
                    matched.clientName(), matched.originalName(), args);

            StringBuilder sb = new StringBuilder();
            if (result.content() != null) {
                for (McpSchema.Content content : result.content()) {
                    if (content instanceof McpSchema.TextContent text) {
                        sb.append(text.text());
                    }
                }
            }
            String output = sb.toString();
            if (output.isEmpty()) {
                output = "[MCP tool " + tool_key + " executed successfully, no text output]";
            }
            log.info("mcp_call dispatched: {} → {}.{}", tool_key, matched.clientName(), matched.originalName());
            return output;
        } catch (Exception e) {
            log.error("mcp_call failed for {} (server={}, tool={}): {}",
                    tool_key, matched.clientName(), matched.originalName(), e.getMessage());
            return "Error calling MCP tool " + tool_key + ": " + e.getMessage();
        }
    }
}