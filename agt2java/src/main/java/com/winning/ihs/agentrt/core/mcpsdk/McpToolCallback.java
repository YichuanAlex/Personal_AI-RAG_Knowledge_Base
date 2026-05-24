package com.winning.ihs.agentrt.core.mcpsdk;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;

import java.util.Map;
import java.util.function.BiConsumer;

/**
 * Spring AI ToolCallback 的 MCP 工具封装。
 * 将工具调用委托给底层 MCP 客户端执行。
 * 从 McpClientService 中提取而来。
 */
class McpToolCallback implements org.springframework.ai.tool.ToolCallback {

    private static final Logger log = LoggerFactory.getLogger(McpToolCallback.class); // 日志记录器
    private static final ObjectMapper JSON = new ObjectMapper(); // JSON 序列化/反序列化工具

    private final String clientName; // MCP 客户端名称标识
    private McpSyncClient client; // MCP 同步客户端实例
    private final McpSchema.Tool tool; // MCP 工具定义（名称、描述、输入参数等）
    private final String runtimeToolName; // 运行时工具名称（可能包含客户端前缀，用于避免名称冲突）
    private final Map<String, McpSyncClient> clients; // 所有 MCP 客户端映射，用于获取活跃连接
    private final BiConsumer<String, Exception> onDisconnect; // 断连回调，当工具调用异常时触发清理

    /** 构造 MCP 工具回调实例 */
    McpToolCallback(String clientName, McpSyncClient client, McpSchema.Tool tool, String runtimeToolName,
                    Map<String, McpSyncClient> clients, BiConsumer<String, Exception> onDisconnect) {
        this.clientName = clientName;
        this.client = client;
        this.tool = tool;
        this.runtimeToolName = runtimeToolName;
        this.clients = clients;
        this.onDisconnect = onDisconnect;
    }

    /** 获取工具定义，包含名称、描述和输入参数 JSON Schema */
    @Override
    public org.springframework.ai.tool.definition.ToolDefinition getToolDefinition() {
        String inputSchema = "{}"; // 默认为空 JSON Schema
        if (tool.inputSchema() != null) {
            try {
                // 将 MCP 工具的输入参数 Schema 序列化为 JSON 字符串
                inputSchema = JSON.writeValueAsString(tool.inputSchema());
            } catch (Exception e) {
                // 序列化失败时降级为空 Schema
                log.warn("Failed to serialize MCP tool input schema, fallback to empty schema", Map.of(
                        "client", clientName,
                        "tool", runtimeToolName,
                        "error", e.getMessage()
                ));
            }
        }
        // 构建并返回 Spring AI 的工具定义对象
        return org.springframework.ai.tool.definition.ToolDefinition.builder()
                .name(runtimeToolName)
                .description(tool.description() != null ? tool.description() : "")
                .inputSchema(inputSchema)
                .build();
    }

    /** 执行 MCP 工具调用，将参数传递给 MCP 客户端并返回结果 */
    @Override
    public String call(String toolInput) {
        // 从客户端映射中获取当前活跃的 MCP 连接
        McpSyncClient activeClient = clients.get(clientName);
        if (activeClient == null) {
            // 客户端未连接时返回错误信息
            return "Error calling MCP tool " + runtimeToolName + ": client not connected";
        }
        try {
            // 解析工具输入参数为 Map
            Map<String, Object> arguments = parseToolInput(toolInput);
            // 通过 MCP 客户端调用工具
            McpSchema.CallToolResult result = activeClient.callTool(
                    new McpSchema.CallToolRequest(tool.name(), arguments)
            );
            // 拼接工具返回的文本内容
            StringBuilder sb = new StringBuilder();
            if (result.content() != null) {
                for (McpSchema.Content content : result.content()) {
                    // 仅提取 TextContent 类型的内容
                    if (content instanceof McpSchema.TextContent text) {
                        sb.append(text.text());
                    }
                }
            }
            return sb.toString();
        } catch (Exception e) {
            // 调用异常时触发断连回调，通知上层清理失效连接
            onDisconnect.accept(clientName, e);
            return "Error calling MCP tool " + runtimeToolName + ": " + e.getMessage();
        }
    }

    /** 解析工具输入字符串为参数 Map，支持 JSON 格式和纯文本降级 */
    private Map<String, Object> parseToolInput(String toolInput) {
        // 空输入返回空 Map
        if (toolInput == null || toolInput.isBlank()) return Map.of();
        try {
            // 尝试将输入解析为 JSON Map
            return JSON.readValue(toolInput, new TypeReference<Map<String, Object>>() {});
        } catch (Exception e) {
            // JSON 解析失败时降级为原始文本输入
            log.warn("Failed to parse MCP tool input as JSON, fallback to raw input", Map.of(
                    "client", clientName,
                    "tool", runtimeToolName,
                    "error", e.getMessage()
            ));
            // 将原始文本作为 "input" 键的值
            return Map.of("input", toolInput);
        }
    }

    /** 获取 MCP 客户端实例 */
    public McpSyncClient getClient() { return this.client; }
    /** 设置 MCP 客户端实例（用于连接重建后更新引用） */
    public void setClient(McpSyncClient client) { this.client = client; }
}