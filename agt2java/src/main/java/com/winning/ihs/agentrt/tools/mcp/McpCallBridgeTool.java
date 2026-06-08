package com.winning.ihs.agentrt.tools.mcp;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import com.winning.ihs.agentrt.core.mcpsdk.McpToolInfo;
import io.modelcontextprotocol.spec.McpSchema;
import jakarta.annotation.PostConstruct;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.List;
import java.util.Map;

/**
    * MCP 工具调用桥 — 搜索模式下 LLM 通过此工具真正调用 MCP 工具
    * 解决 mcp_search 发现工具后 LLM 无法直接调用的问题：
    * LLM 的工具列表中没有 MCP 工具函数（搜索模式下仅注入 mcp_search）
    * 因此需要 mcp_call 作为通用桥接来执行实际的 MCP 工具调用
 */
public class McpCallBridgeTool {

    private static final Logger log = LoggerFactory.getLogger(McpCallBridgeTool.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    public static volatile McpCallBridgeTool INSTANCE;

    @PostConstruct
    public void init() {
        INSTANCE = this;
    }

    private static final String PROMPT_EN =
            "Call an MCP tool discovered via mcp_search. Use this when mcp_search returns a tool " +
            "you want to invoke — pass the tool_key and arguments. " +
            "This is the ONLY way to actually execute MCP tools in search mode.";

    private static final String PROMPT_ZH =
            "调用通过 mcp_search 发现的 MCP 工具。当 mcp_search 返回你想使用的工具时，使用此工具传入 " +
            "tool_key 和 arguments 来实际执行。这是搜索模式下调用 MCP 工具的唯一方式。";

    public static String prompt() {
        return "zh".equals(AgentRTProp.INSTANCE.getLanguage()) ? PROMPT_ZH : PROMPT_EN;
    }

    @Tool(name = "mcp_call", description = "Call an MCP tool by its key (discovered via mcp_search). Pass the tool_key and a JSON arguments string. This is the bridge to actually execute MCP tools.")
    public String mcpCall(
            @ToolParam(description = "The tool key returned by mcp_search, e.g. 'mdt_clinical_consultation_application_page'") String tool_key,
            @ToolParam(description = "JSON string of arguments for the tool, e.g. '{\"page\":1,\"size\":3}'. Can be empty string '{}' if no arguments needed.") String arguments) {

        if (tool_key == null || tool_key.isBlank()) {
            return "Error: 'tool_key' parameter is required. Use the tool key from mcp_search results.";
        }

        if (McpClientService.INSTANCE == null) {
            return "Error: MCP client service not initialized.";
        }

        // 查找匹配的 MCP 工具
        List<McpToolInfo> allTools;
        try {
            allTools = McpClientService.INSTANCE.getToolInfoList();
        } catch (Exception e) {
            log.error("Failed to get MCP tool list for mcp_call: {}", e.getMessage());
            return "Error: Failed to retrieve MCP tool list.";
        }

        McpToolInfo matched = null;
        for (McpToolInfo info : allTools) {
            if (info.key().equals(tool_key) || info.originalName().equals(tool_key)) {
                matched = info;
                break;
            }
        }

        if (matched == null) {
            return "Error: MCP tool '" + tool_key + "' not found. Use mcp_search to find available tools.";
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