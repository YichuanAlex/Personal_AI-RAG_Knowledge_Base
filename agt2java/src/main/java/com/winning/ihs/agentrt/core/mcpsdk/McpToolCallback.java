package com.winning.ihs.agentrt.core.mcpsdk;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.McpConfig;
import com.winning.ihs.agentrt.mcp.server.BuiltinMcpToolBridge;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BiConsumer;

/**
 * Spring AI ToolCallback 的 MCP 工具封装 — 将调用委托给底层 MCP 客户端。
 */
class McpToolCallback implements org.springframework.ai.tool.ToolCallback {

    private static final Logger log = LoggerFactory.getLogger(McpToolCallback.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final ExecutorService MCP_CALL_EXECUTOR =
            Executors.newCachedThreadPool(r -> {
                Thread t = new Thread(r, "mcp-tool-call");
                t.setDaemon(true);
                return t;
            });

    private final String clientName;
    private McpSyncClient client;
    private final McpSchema.Tool tool;
    private final String runtimeToolName;
    private final Map<String, McpSyncClient> clients;
    private final BiConsumer<String, Exception> onTransportFailure;

    McpToolCallback(
            String clientName,
            McpSyncClient client,
            McpSchema.Tool tool,
            String runtimeToolName,
            Map<String, McpSyncClient> clients) {
        this(clientName, client, tool, runtimeToolName, clients, null);
    }

    McpToolCallback(
            String clientName,
            McpSyncClient client,
            McpSchema.Tool tool,
            String runtimeToolName,
            Map<String, McpSyncClient> clients,
            BiConsumer<String, Exception> onTransportFailure) {
        this.clientName = clientName;
        this.client = client;
        this.tool = tool;
        this.runtimeToolName = runtimeToolName;
        this.clients = clients;
        this.onTransportFailure = onTransportFailure;
    }

    String originalToolName() {
        return tool.name();
    }

    McpSchema.Tool toolDefinition() {
        return tool;
    }

    @Override
    public org.springframework.ai.tool.definition.ToolDefinition getToolDefinition() {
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

    @Override
    public String call(String toolInput) {
        // builtin —— 进程内直连，无 McpSyncClient，走 BuiltinMcpToolBridge 直接调 handler
        if (BuiltinMcpToolBridge.handles(clientName)) {
            try {
                Map<String, Object> arguments = parseToolInput(toolInput);
                McpSchema.CallToolResult result =
                        BuiltinMcpToolBridge.callTool(clientName, tool.name(), arguments);
                StringBuilder sb = new StringBuilder();
                if (result.content() != null) {
                    for (McpSchema.Content content : result.content()) {
                        if (content instanceof McpSchema.TextContent text) {
                            sb.append(text.text());
                        }
                    }
                }
                String out = sb.toString();
                return out.isEmpty()
                        ? "[MCP tool " + runtimeToolName + " executed successfully, no text output]"
                        : out;
            } catch (Exception e) {
                log.warn("Builtin MCP tool {} call failed on server {}: {}",
                        tool.name(), clientName, e.getMessage());
                return "Error calling MCP tool " + runtimeToolName + ": " + e.getMessage();
            }
        }

        McpCircuitBreaker breaker = McpClientService.INSTANCE.getCircuitBreaker(clientName);
        if (breaker != null && !breaker.allowCall()) {
            return breaker.getFailureMessage();
        }

        McpSyncClient activeClient = clients.get(clientName);
        if (activeClient == null) {
            if (breaker != null) {
                breaker.recordFailure();
            }
            return "Error calling MCP tool " + runtimeToolName + ": client not connected";
        }

        try {
            Map<String, Object> arguments = parseToolInput(toolInput);
            int timeoutMs = getServerTimeoutMs();

            McpSchema.CallToolResult result;
            if (timeoutMs > 0) {
                Future<McpSchema.CallToolResult> future = MCP_CALL_EXECUTOR.submit(() ->
                        activeClient.callTool(new McpSchema.CallToolRequest(tool.name(), arguments)));
                try {
                    result = future.get(timeoutMs, TimeUnit.MILLISECONDS);
                } catch (TimeoutException e) {
                    future.cancel(true);
                    throw new McpTimeoutException(clientName, tool.name(), timeoutMs);
                }
            } else {
                result = activeClient.callTool(new McpSchema.CallToolRequest(tool.name(), arguments));
            }

            StringBuilder sb = new StringBuilder();
            if (result.content() != null) {
                for (McpSchema.Content content : result.content()) {
                    if (content instanceof McpSchema.TextContent text) {
                        sb.append(text.text());
                    }
                }
            }

            if (breaker != null) {
                breaker.recordSuccess();
            }
            return sb.toString();

        } catch (McpTimeoutException e) {
            if (breaker != null) {
                breaker.recordFailure();
            }
            log.warn("MCP tool {} timed out on server {} after {}ms",
                    tool.name(), clientName, e.getTimeoutMs());
            return "MCP tool call timed out after " + e.getTimeoutMs() + "ms: "
                    + "server=" + clientName + ", tool=" + tool.name();

        } catch (Exception e) {
            if (breaker != null) {
                breaker.recordFailure();
            }
            if (onTransportFailure != null && McpCapabilityReader.isLikelyTransportFailure(e)) {
                onTransportFailure.accept(clientName, e);
            }
            return "Error calling MCP tool " + runtimeToolName + ": " + e.getMessage();
        }
    }

    private int getServerTimeoutMs() {
        McpConfig config = AgentRTProp.INSTANCE.getMcp() != null
                ? AgentRTProp.INSTANCE.getMcp().get(clientName) : null;
        return config != null ? config.getToolTimeoutMs() : 30000;
    }

    private Map<String, Object> parseToolInput(String toolInput) {
        if (toolInput == null || toolInput.isBlank()) {
            return Map.of();
        }
        try {
            return JSON.readValue(toolInput, new TypeReference<Map<String, Object>>() {});
        } catch (Exception e) {
            log.warn("Failed to parse MCP tool input as JSON, fallback to raw input", Map.of(
                    "client", clientName,
                    "tool", runtimeToolName,
                    "error", e.getMessage()
            ));
            return Map.of("input", toolInput);
        }
    }

    public McpSyncClient getClient() {
        return client;
    }

    public void setClient(McpSyncClient client) {
        this.client = client;
    }
}
