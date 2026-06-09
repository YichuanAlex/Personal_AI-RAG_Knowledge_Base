package com.winning.ihs.agentrt.core.mcpsdk;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.McpConfig;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
    * MCP 能力中枢 — 从已连接的 MCP 客户端聚合工具/提示/资源
    * 工具列表在连接成功或 tools 变更时刷新并缓存，避免每轮 LLM turn 重复 listTools RPC
 */
class McpCapabilityHub {

    private static final Logger log = LoggerFactory.getLogger(McpCapabilityHub.class);

    private final Map<String, McpSyncClient> clients;
    private final Map<String, String> statusMap;
    private final McpReconnectManager reconnectManager;
    private final ConcurrentHashMap<String, ServerCapabilityCache> serverCache = new ConcurrentHashMap<>();
    private volatile List<org.springframework.ai.tool.ToolCallback> aggregatedToolCallbacks = List.of();

    McpCapabilityHub(Map<String, McpSyncClient> clients, Map<String, String> statusMap,
                      McpReconnectManager reconnectManager) {
        this.clients = clients;
        this.statusMap = statusMap;
        this.reconnectManager = reconnectManager;
    }

    /** 连接成功后刷新该 server 的能力缓存 */
    void onServerConnected(String name, McpSyncClient client) {
        refreshServer(name, client);
    }

    /** 断连或移除时清除该 server 的缓存 */
    void onServerDisconnected(String name) {
        serverCache.remove(name);
        rebuildAggregate();
    }

    /** MCP tools 变更通知 — 重新 listTools 并更新缓存 */
    void onToolsChanged(String name) {
        McpSyncClient client = clients.get(name);
        if (client != null && "connected".equals(statusMap.get(name))) {
            refreshServer(name, client);
        }
    }

    ServerCapabilityCache getServerCache(String name) {
        return serverCache.get(name);
    }

    /** 聚合所有已连接客户端的工具列表 — 构造 key = 客户端名_工具名，跳过非 connected 客户端 */
    List<McpToolInfo> aggregateTools() {
        ensureConnectedServersCached();
        List<McpToolInfo> allTools = new ArrayList<>();
        for (ServerCapabilityCache entry : serverCache.values()) {
            allTools.addAll(entry.toolInfos());
        }
        return allTools;
    }

    /** 聚合所有已连接客户端的提示列表 — key = 客户端名:提示名 */
    List<McpPromptInfo> aggregatePrompts() {
        ensureConnectedServersCached();
        List<McpPromptInfo> allPrompts = new ArrayList<>();
        for (Map.Entry<String, ServerCapabilityCache> entry : serverCache.entrySet()) {
            String clientName = entry.getKey();
            for (String promptName : entry.getValue().promptNames()) {
                allPrompts.add(new McpPromptInfo(clientName + ":" + promptName, promptName, clientName, null));
            }
        }
        return allPrompts;
    }

    /** 聚合所有已连接客户端的资源列表 — key = 客户端名:资源名 */
    List<McpResourceInfo> aggregateResources() {
        ensureConnectedServersCached();
        List<McpResourceInfo> allResources = new ArrayList<>();
        for (Map.Entry<String, ServerCapabilityCache> entry : serverCache.entrySet()) {
            String clientName = entry.getKey();
            for (String resourceName : entry.getValue().resourceNames()) {
                allResources.add(new McpResourceInfo(clientName + ":" + resourceName, resourceName, clientName, null));
            }
        }
        return allResources;
    }

    /** 获取所有工具的 Spring AI ToolCallback 包装 — 返回缓存快照 */
    List<org.springframework.ai.tool.ToolCallback> getToolCallbacks() {
        ensureConnectedServersCached();
        return aggregatedToolCallbacks;
    }

    int getToolCount() {
        return getToolCallbacks().size();
    }

    /** 列出所有客户端的完整状态信息 — 优先读缓存，避免重复 listTools */
    List<McpClientInfo> listClients() {
        ensureConnectedServersCached();
        List<McpClientInfo> result = new ArrayList<>();
        Map<String, McpConfig> configs = AgentRTProp.INSTANCE.getMcp();
        if (configs != null) {
            for (Map.Entry<String, McpConfig> entry : configs.entrySet()) {
                String name = entry.getKey();
                McpConfig config = entry.getValue();
                String status = statusMap.getOrDefault(name, config.isEnabled() ? "disconnected" : "disabled");
                List<String> tools = List.of();
                List<String> prompts = List.of();
                List<String> resources = List.of();
                if ("connected".equals(status)) {
                    ServerCapabilityCache cache = serverCache.get(name);
                    if (cache != null) {
                        tools = cache.toolNames();
                        prompts = cache.promptNames();
                        resources = cache.resourceNames();
                    }
                }
                result.add(new McpClientInfo(name, config.getType(), status, config.getUrl(),
                        McpClientService.configToMap(config), tools, prompts, resources));
            }
        }
        return result;
    }

    private void ensureConnectedServersCached() {
        pruneDisconnectedServers();
        for (Map.Entry<String, McpSyncClient> entry : clients.entrySet()) {
            String name = entry.getKey();
            if (!"connected".equals(statusMap.get(name))) {
                continue;
            }
            if (!serverCache.containsKey(name)) {
                refreshServer(name, entry.getValue());
            }
        }
        rebuildAggregate();
    }

    private void pruneDisconnectedServers() {
        serverCache.keySet().removeIf(name -> !"connected".equals(statusMap.get(name)));
    }

    private void refreshServer(String name, McpSyncClient client) {
        try {
            serverCache.put(name, buildServerCache(name, client));
            rebuildAggregate();
        } catch (Exception e) {
            log.warn("Failed to refresh MCP capability cache for {}: {}", name, e.getMessage());
            serverCache.remove(name);
            rebuildAggregate();
            reconnectManager.handleRuntimeDisconnect(name, e);
        }
    }

    private ServerCapabilityCache buildServerCache(String name, McpSyncClient client) {
        List<McpToolInfo> toolInfos = new ArrayList<>();
        List<org.springframework.ai.tool.ToolCallback> toolCallbacks = new ArrayList<>();
        List<String> toolNames = new ArrayList<>();
        List<String> promptNames = new ArrayList<>();
        List<String> resourceNames = new ArrayList<>();

        try {
            for (McpSchema.Tool tool : client.listTools().tools()) {
                String toolKey = sanitize(name) + "_" + sanitize(tool.name());
                toolNames.add(tool.name());
                Map<String, Object> schema = extractInputSchema(tool);
                toolInfos.add(new McpToolInfo(toolKey, tool.name(), name, tool.description(), schema));
                toolCallbacks.add(new McpToolCallback(name, client, tool, toolKey,
                        clients, reconnectManager::handleRuntimeDisconnect));
            }
        } catch (Exception e) {
            log.error("Failed to list tools for MCP {}: {}", name, e.getMessage());
            throw e;
        }

        try {
            promptNames = client.listPrompts().prompts().stream()
                    .map(McpSchema.Prompt::name)
                    .collect(Collectors.toList());
        } catch (Exception e) {
            log.debug("MCP {} does not support prompts/list (non-fatal): {}", name, e.getMessage());
        }

        try {
            resourceNames = client.listResources().resources().stream()
                    .map(McpSchema.Resource::name)
                    .collect(Collectors.toList());
        } catch (Exception e) {
            log.debug("MCP {} does not support resources/list (non-fatal): {}", name, e.getMessage());
        }

        return new ServerCapabilityCache(
                List.copyOf(toolInfos),
                List.copyOf(toolCallbacks),
                List.copyOf(toolNames),
                List.copyOf(promptNames),
                List.copyOf(resourceNames));
    }

    private static Map<String, Object> extractInputSchema(McpSchema.Tool tool) {
        if (tool.inputSchema() == null) {
            return null;
        }
        Map<String, Object> schema = new java.util.HashMap<>();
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
        return schema;
    }

    private void rebuildAggregate() {
        List<org.springframework.ai.tool.ToolCallback> all = new ArrayList<>();
        for (Map.Entry<String, McpSyncClient> entry : clients.entrySet()) {
            String name = entry.getKey();
            if (!"connected".equals(statusMap.get(name))) {
                continue;
            }
            ServerCapabilityCache cache = serverCache.get(name);
            if (cache != null) {
                all.addAll(cache.toolCallbacks());
            }
        }
        aggregatedToolCallbacks = List.copyOf(all);
    }

    record ServerCapabilityCache(
            List<McpToolInfo> toolInfos,
            List<org.springframework.ai.tool.ToolCallback> toolCallbacks,
            List<String> toolNames,
            List<String> promptNames,
            List<String> resourceNames) {}

    /** 清理名称中的非字母数字字符 — 替换为下划线，确保工具 key 格式安全 */
    private static String sanitize(String name) {
        return name.replaceAll("[^a-zA-Z0-9]", "_");
    }
}
