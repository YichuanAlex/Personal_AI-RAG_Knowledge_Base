package com.winning.ihs.agentrt.core.mcpsdk;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.McpConfig;
import com.winning.ihs.agentrt.mcp.conn.BuiltinMcpIds;
import com.winning.ihs.agentrt.mcp.server.BuiltinMcpSvrRegistry;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.server.McpStatelessServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;

/**
 * MCP 连接与能力统一存储 — 活连接、状态、工具缓存的唯一数据源。
 * {@link McpClientInfo} 读取时由 status + 配置 + 工具缓存实时拼装，不另存快照。
 */
final class McpConnectionStore {

    private static final Logger log = LoggerFactory.getLogger(McpConnectionStore.class);

    private final ConcurrentHashMap<String, McpSyncClient> clients = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, String> status = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, List<org.springframework.ai.tool.ToolCallback>> toolCallbacksByServer =
            new ConcurrentHashMap<>();
    private final BiConsumer<String, Exception> onTransportFailure;

    McpConnectionStore(BiConsumer<String, Exception> onTransportFailure) {
        this.onTransportFailure = onTransportFailure;
    }

    // ── 连接状态 ─────────────────────────────────────────────────────

    boolean isConnected(String name) {
        return name != null && !name.isBlank() && "connected".equals(status.get(name));
    }

    String statusOf(String name) {
        return name == null ? null : status.get(name);
    }

    McpSyncClient client(String name) {
        return name == null ? null : clients.get(name);
    }

    Set<String> registeredNames() {
        Set<String> names = new HashSet<>(clients.keySet());
        names.addAll(status.keySet());
        return names;
    }

    Set<String> filterConnected(Collection<String> candidates) {
        if (candidates == null || candidates.isEmpty()) {
            return Set.of();
        }
        Set<String> connected = new HashSet<>();
        for (String name : candidates) {
            if (isConnected(name)) {
                connected.add(name);
            }
        }
        return connected;
    }

    void setConnecting(String name) {
        status.put(name, "connecting");
    }

    void setConnected(String name, McpSyncClient client) {
        // ConcurrentHashMap 不允许 null value；builtin 进程内直连无 McpSyncClient，
        // 不 put（client(name) 返回 null 由各调用方 builtin 分支处理），仅置 connected 状态。
        if (client != null) {
            clients.put(name, client);
        } else {
            clients.remove(name);
        }
        status.put(name, "connected");
    }

    void dropClient(String name) {
        clients.remove(name);
    }

    void setReconnecting(String name) {
        clients.remove(name);
        status.put(name, "reconnecting");
    }

    void setFailed(String name) {
        status.put(name, "failed");
    }

    void setDisabled(String name) {
        clients.remove(name);
        status.put(name, "disabled");
    }

    void remove(String name) {
        clients.remove(name);
        status.remove(name);
        toolCallbacksByServer.remove(name);
    }

    Map<String, McpSyncClient> clientsView() {
        return clients;
    }

    Map<String, String> statusView() {
        return status;
    }

    // ── 工具缓存 ─────────────────────────────────────────────────────

    void onServerConnected(String name) {
        invalidateToolCache(name);
        reloadTools(name);
    }

    void onServerDisconnected(String name) {
        invalidateToolCache(name);
    }

    void invalidateToolCache(String name) {
        if (name != null && !name.isBlank()) {
            toolCallbacksByServer.remove(name);
        }
    }

    void reloadTools(String name) {
        if (!isConnected(name)) {
            return;
        }
        invalidateToolCache(name);
        cachedToolsForServer(name);
    }

    List<McpToolInfo> listToolInfos() {
        List<McpToolInfo> all = new ArrayList<>();
        for (String serverName : registeredNames()) {
            if (!isConnected(serverName)) {
                continue;
            }
            all.addAll(listToolInfosForServer(serverName));
        }
        return all;
    }

    int countToolsForServers(Collection<String> serverNames) {
        if (serverNames == null || serverNames.isEmpty()) {
            return 0;
        }
        int total = 0;
        for (String server : serverNames) {
            if (server == null || server.isBlank()) {
                continue;
            }
            total += cachedToolsForServer(server).size();
        }
        return total;
    }

    List<org.springframework.ai.tool.ToolCallback> getToolCallbacksForServers(Collection<String> serverNames) {
        if (serverNames == null || serverNames.isEmpty()) {
            return List.of();
        }
        List<org.springframework.ai.tool.ToolCallback> result = new ArrayList<>();
        for (String server : serverNames) {
            if (server == null || server.isBlank()) {
                continue;
            }
            result.addAll(cachedToolsForServer(server));
        }
        return result;
    }

    List<org.springframework.ai.tool.ToolCallback> getToolCallbacks() {
        return getToolCallbacksForServers(new ArrayList<>(registeredNames()));
    }

    List<String> listClientNames() {
        return new ArrayList<>(registeredNames());
    }

    // ── 客户端信息（实时拼装）────────────────────────────────────────

    McpClientInfo getClientInfo(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        Map<String, McpConfig> configs = AgentRTProp.INSTANCE.getMcp();
        if (configs == null) {
            return null;
        }
        McpConfig config = configs.get(name);
        if (config == null) {
            return null;
        }
        return buildClientInfo(name, config);
    }

    List<McpClientInfo> listClients() {
        Map<String, McpConfig> configs = AgentRTProp.INSTANCE.getMcp();
        if (configs == null || configs.isEmpty()) {
            return List.of();
        }
        List<McpClientInfo> result = new ArrayList<>();
        for (Map.Entry<String, McpConfig> entry : configs.entrySet()) {
            result.add(buildClientInfo(entry.getKey(), entry.getValue()));
        }
        return result;
    }

    private McpClientInfo buildClientInfo(String name, McpConfig config) {
        String currentStatus = statusOf(name);
        if (currentStatus == null) {
            currentStatus = config.isEnabled() ? "disconnected" : "disabled";
        }
        List<String> tools = isConnected(name) ? toolNamesFromCache(name) : List.of();
        return new McpClientInfo(
                name, config.getType(), currentStatus, config.getUrl(),
                McpClientService.configToMap(config), tools, List.of(), List.of());
    }

    void seedToolNamesForTest(String name, List<String> toolNames) {
        if (name == null || name.isBlank() || toolNames == null) {
            return;
        }
        List<org.springframework.ai.tool.ToolCallback> placeholders = toolNames.stream()
                .map(toolName -> new McpToolCallback(
                        name, null, stubTool(toolName), sanitize(name) + "_" + sanitize(toolName),
                        clientsView(), onTransportFailure))
                .collect(Collectors.toList());
        toolCallbacksByServer.put(name, placeholders);
    }

    private static McpSchema.Tool stubTool(String name) {
        return new McpSchema.Tool(name, null, null, null, null, null, null);
    }

    private List<McpToolInfo> listToolInfosForServer(String serverName) {
        List<McpToolInfo> tools = new ArrayList<>();
        for (org.springframework.ai.tool.ToolCallback cb : cachedToolsForServer(serverName)) {
            if (cb instanceof McpToolCallback mtc) {
                tools.add(toToolInfo(serverName, mtc));
            }
        }
        return tools;
    }

    private static McpToolInfo toToolInfo(String serverName, McpToolCallback callback) {
        McpSchema.Tool tool = callback.toolDefinition();
        String toolKey = sanitize(serverName) + "_" + sanitize(tool.name());
        Map<String, Object> schema = null;
        if (tool.inputSchema() != null) {
            schema = new HashMap<>();
            schema.put("type", tool.inputSchema().type());
            if (tool.inputSchema().properties() != null) {
                schema.put("properties", tool.inputSchema().properties());
            }
            if (tool.inputSchema().required() != null) {
                schema.put("required", tool.inputSchema().required());
            }
            if (tool.inputSchema().additionalProperties() != null) {
                schema.put("additionalProperties", tool.inputSchema().additionalProperties());
            }
        }
        return new McpToolInfo(toolKey, tool.name(), serverName, tool.description(), schema);
    }

    private List<String> toolNamesFromCache(String serverName) {
        return cachedToolsForServer(serverName).stream()
                .filter(McpToolCallback.class::isInstance)
                .map(cb -> ((McpToolCallback) cb).originalToolName())
                .collect(Collectors.toList());
    }

    private List<org.springframework.ai.tool.ToolCallback> cachedToolsForServer(String serverName) {
        if (!isConnected(serverName)) {
            toolCallbacksByServer.remove(serverName);
            return List.of();
        }
        return toolCallbacksByServer.computeIfAbsent(serverName, this::loadToolCallbacksForServer);
    }

    private List<org.springframework.ai.tool.ToolCallback> loadToolCallbacksForServer(String name) {
        if (!isConnected(name)) {
            return List.of();
        }
        // builtin —— 进程内直连，无 McpSyncClient，工具定义从 BuiltinMcpSvrRegistry 加载
        if (BuiltinMcpIds.isBuiltin(name) && BuiltinMcpSvrRegistry.isRegistered(name)) {
            return loadBuiltinToolCallbacks(name);
        }
        McpSyncClient mcpClient = client(name);
        if (mcpClient == null) {
            return List.of();
        }
        List<org.springframework.ai.tool.ToolCallback> result = new ArrayList<>();
        try {
            for (McpSchema.Tool tool : McpCapabilityReader.listTools(mcpClient)) {
                String rtName = sanitize(name) + "_" + sanitize(tool.name());
                result.add(new McpToolCallback(
                        name, mcpClient, tool, rtName, clientsView(), onTransportFailure));
            }
        } catch (Exception e) {
            log.warn("Failed to load tools for MCP server {}: {}", name, e.getMessage());
        }
        return List.copyOf(result);
    }

    /**
     * builtin MCP 工具加载 —— 从 {@link BuiltinMcpSvrRegistry} 拿工具规格，
     * 构造 {@link McpToolCallback}（client 传 null，因 McpClientService.callTool 已先走
     * BuiltinMcpToolBridge 进程内直连短路，不会用到 client）。
     */
    private List<org.springframework.ai.tool.ToolCallback> loadBuiltinToolCallbacks(String name) {
        List<org.springframework.ai.tool.ToolCallback> result = new ArrayList<>();
        for (McpStatelessServerFeatures.SyncToolSpecification spec : BuiltinMcpSvrRegistry.toolsOf(name).values()) {
            McpSchema.Tool tool = spec.tool();
            String rtName = sanitize(name) + "_" + sanitize(tool.name());
            result.add(new McpToolCallback(
                    name, null, tool, rtName, clientsView(), onTransportFailure));
        }
        return List.copyOf(result);
    }

    private static String sanitize(String name) {
        return name.replaceAll("[^a-zA-Z0-9]", "_");
    }
}
