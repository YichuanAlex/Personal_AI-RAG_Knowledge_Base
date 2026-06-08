package com.winning.ihs.agentrt.core.mcpsdk;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.McpConfig;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;

import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BiConsumer;

/**
    * Spring AI ToolCallback 的 MCP 工具封装
    * 将工具调用委托给底层 MCP 客户端执行
    * 从 McpClientService 中提取而来
 */
class McpToolCallback implements org.springframework.ai.tool.ToolCallback {

    private static final Logger log = LoggerFactory.getLogger(McpToolCallback.class); // 日志记录器
    private static final ObjectMapper JSON = new ObjectMapper(); // JSON 序列化/反序列化工具
    /** 专用线程池 — 用于包裹 MCP 工具调用以实现超时控制，避免阻塞调用线程 */
    private static final ExecutorService MCP_CALL_EXECUTOR =
            Executors.newCachedThreadPool(r -> {
                Thread t = new Thread(r, "mcp-tool-call");
                t.setDaemon(true);
                return t;
            });

    private final String clientName; // MCP 客户端名称标识
    private McpSyncClient client; // MCP 同步客户端实例
    private final McpSchema.Tool tool; // MCP 工具定义（名称、描述、输入参数等）
    private final String runtimeToolName; // 运行时工具名称（可能包含客户端前缀，用于避免名称冲突）
    private final org.springframework.ai.tool.definition.ToolDefinition toolDefinition;
    private final Map<String, McpSyncClient> clients; // 所有 MCP 客户端映射，用于获取活跃连接
    private final BiConsumer<String, Exception> onDisconnect; // 断连回调，当工具调用异常时触发清理

    /** 构造 MCP 工具回调实例 */
    McpToolCallback(String clientName, McpSyncClient client, McpSchema.Tool tool, String runtimeToolName,
                    Map<String, McpSyncClient> clients, BiConsumer<String, Exception> onDisconnect) {
        this.clientName = clientName;
        this.client = client;
        this.tool = tool;
        this.runtimeToolName = runtimeToolName;
        this.toolDefinition = buildToolDefinition(tool, runtimeToolName, clientName);
        this.clients = clients;
        this.onDisconnect = onDisconnect;
    }

    private static org.springframework.ai.tool.definition.ToolDefinition buildToolDefinition(
            McpSchema.Tool tool, String runtimeToolName, String clientName) {
        String inputSchema = "{}";
        if (tool.inputSchema() != null) {
            try {
                inputSchema = JSON.writeValueAsString(tool.inputSchema());
            } catch (Exception e) {
                log.warn("Failed to serialize MCP tool input schema, fallback to empty schema", Map.of(
                        "client", clientName,
                        "tool", runtimeToolName,
                        "error", e.getMessage()
                ));
            }
        }
        return org.springframework.ai.tool.definition.ToolDefinition.builder()
                .name(runtimeToolName)
                .description(tool.description() != null ? tool.description() : "")
                .inputSchema(inputSchema)
                .build();
    }

    /** 获取工具定义，包含名称、描述和输入参数 JSON Schema */
    @Override
    public org.springframework.ai.tool.definition.ToolDefinition getToolDefinition() {
        return toolDefinition;
    }

    /** 执行 MCP 工具调用 — 含熔断器检查 + 超时保护 + 选择性断连处理 */
    @Override
    public String call(String toolInput) {
        // 1. 熔断器检查 — allowCall() 只检查状态，不计数
        McpCircuitBreaker breaker = McpClientService.INSTANCE.getCircuitBreaker(clientName);
        if (breaker != null && !breaker.allowCall()) {
            return breaker.getFailureMessage();
        }

        // 2. 获取活跃客户端
        McpSyncClient activeClient = clients.get(clientName);
        if (activeClient == null) {
            if (breaker != null) breaker.recordFailure();
            return "Error calling MCP tool " + runtimeToolName + ": client not connected";
        }

        try {
            // 3. 解析参数
            Map<String, Object> arguments = parseToolInput(toolInput);
            int timeoutMs = getServerTimeoutMs();

            // 4. 超时包裹 — 用专用线程池 + Future.get(timeout)
            McpSchema.CallToolResult result;
            if (timeoutMs > 0) {
                Future<McpSchema.CallToolResult> future = MCP_CALL_EXECUTOR.submit(() ->
                        activeClient.callTool(
                                new McpSchema.CallToolRequest(tool.name(), arguments)));
                try {
                    result = future.get(timeoutMs, TimeUnit.MILLISECONDS);
                } catch (TimeoutException e) {
                    future.cancel(true);  // 尝试中断底层线程
                    throw new McpTimeoutException(clientName, tool.name(), timeoutMs);
                }
            } else {
                result = activeClient.callTool(
                        new McpSchema.CallToolRequest(tool.name(), arguments));
            }

            // 5. 提取文本内容
            StringBuilder sb = new StringBuilder();
            if (result.content() != null) {
                for (McpSchema.Content content : result.content()) {
                    if (content instanceof McpSchema.TextContent text) {
                        sb.append(text.text());
                    }
                }
            }

            // 6. 成功 — 重置熔断器
            if (breaker != null) breaker.recordSuccess();
            return sb.toString();

        } catch (McpTimeoutException e) {
            // 超时不触发 onDisconnect，仅记录警告（超时≠断连，可能只是工具执行慢）
            if (breaker != null) breaker.recordFailure();
            log.warn("MCP tool {} timed out on server {} after {}ms",
                    tool.name(), clientName, e.getTimeoutMs());
            return "MCP tool call timed out after " + e.getTimeoutMs() + "ms: "
                    + "server=" + clientName + ", tool=" + tool.name();

        } catch (Exception e) {
            // 连接级错误才触发重连 + 熔断
            if (breaker != null) breaker.recordFailure();
            onDisconnect.accept(clientName, e);
            return "Error calling MCP tool " + runtimeToolName + ": " + e.getMessage();
        }
    }

    /** 获取当前 server 的工具调用超时时间（毫秒） — 直接用 McpConfig，不走中间类型 */
    private int getServerTimeoutMs() {
        McpConfig config = AgentRTProp.INSTANCE.getMcp() != null
                ? AgentRTProp.INSTANCE.getMcp().get(clientName) : null;
        return config != null ? config.getToolTimeoutMs() : 30000;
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