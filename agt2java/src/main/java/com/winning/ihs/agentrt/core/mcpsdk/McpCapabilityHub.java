package com.winning.ihs.agentrt.core.mcpsdk;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.McpConfig;
import com.winning.ihs.agentrt.core.shedule.McpReconnectManager;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * MCP 能力中枢 — 从已连接的 MCP 客户端聚合工具/提示/资源。
 * 从 McpClientService 中提取的独立类，负责遍历所有客户端并汇总能力列表。
 * 跳过非 connected 状态的客户端，处理聚合过程中的运行时断线。
 * 工具调用执行（含熔断+超时）由 McpClientService.callTool() 统一处理。
 */
class McpCapabilityHub {

    private static final Logger log = LoggerFactory.getLogger(McpCapabilityHub.class);
    private final Map<String, McpSyncClient> clients;
    private final Map<String, String> statusMap;
    private final McpReconnectManager reconnectManager;

    McpCapabilityHub(Map<String, McpSyncClient> clients, Map<String, String> statusMap,
                      McpReconnectManager reconnectManager) {
        this.clients = clients;
        this.statusMap = statusMap;
        this.reconnectManager = reconnectManager;
    }

    /** 聚合所有已连接客户端的工具列表 — 构造 key = 客户端名_工具名，跳过非 connected 客户端 */
    @SuppressWarnings("unchecked")
    List<McpToolInfo> aggregateTools() {
        List<McpToolInfo> allTools = new ArrayList<>();
        for (Map.Entry<String, McpSyncClient> entry : clients.entrySet()) {
            String clientName = entry.getKey();
            McpSyncClient client = entry.getValue();
            if (!"connected".equals(statusMap.get(clientName))) continue;
            try {
                for (McpSchema.Tool tool : client.listTools().tools()) {
                    String toolKey = sanitize(clientName) + "_" + sanitize(tool.name());
                    // 提取 inputSchema（MCP SDK 中为 JsonSchema record，转为 Map 表示）
                    Map<String, Object> schema = null;
                    if (tool.inputSchema() != null) {
                        schema = new java.util.HashMap<>();
                        schema.put("type", tool.inputSchema().type());
                        if (tool.inputSchema().properties() != null) schema.put("properties", tool.inputSchema().properties());
                        if (tool.inputSchema().required() != null) schema.put("required", tool.inputSchema().required());
                        if (tool.inputSchema().additionalProperties() != null) schema.put("additionalProperties", tool.inputSchema().additionalProperties());
                    }
                    allTools.add(new McpToolInfo(toolKey, tool.name(), clientName, tool.description(), schema));
                }
            } catch (Exception e) {
                log.error("Failed to list tools from MCP client {}: {}", clientName, e.getMessage());
                reconnectManager.handleRuntimeDisconnect(clientName, e);
            }
        }
        return allTools;
    }

    /** 聚合所有已连接客户端的提示列表 — key = 客户端名:提示名 */
    List<McpPromptInfo> aggregatePrompts() {
        List<McpPromptInfo> allPrompts = new ArrayList<>();
        for (Map.Entry<String, McpSyncClient> entry : clients.entrySet()) {
            String clientName = entry.getKey();
            if (!"connected".equals(statusMap.get(clientName))) continue;
            try {
                for (McpSchema.Prompt prompt : entry.getValue().listPrompts().prompts())
                    allPrompts.add(new McpPromptInfo(clientName + ":" + prompt.name(), prompt.name(), clientName, prompt.description()));
            } catch (Exception e) {
                log.error("Failed to list prompts from MCP client {}: {}", clientName, e.getMessage());
                reconnectManager.handleRuntimeDisconnect(clientName, e);
            }
        }
        return allPrompts;
    }

    /** 聚合所有已连接客户端的资源列表 — key = 客户端名:资源名 */
    List<McpResourceInfo> aggregateResources() {
        List<McpResourceInfo> allResources = new ArrayList<>();
        for (Map.Entry<String, McpSyncClient> entry : clients.entrySet()) {
            String clientName = entry.getKey();
            if (!"connected".equals(statusMap.get(clientName))) continue;
            try {
                for (McpSchema.Resource resource : entry.getValue().listResources().resources())
                    allResources.add(new McpResourceInfo(clientName + ":" + resource.name(), resource.name(), clientName, resource.description()));
            } catch (Exception e) {
                log.error("Failed to list resources from MCP client {}: {}", clientName, e.getMessage());
                reconnectManager.handleRuntimeDisconnect(clientName, e);
            }
        }
        return allResources;
    }

    /** 获取所有工具的 Spring AI ToolCallback 包装 — 用于注入到 AI 模型工具列表 */
    List<org.springframework.ai.tool.ToolCallback> getToolCallbacks() {
        List<org.springframework.ai.tool.ToolCallback> result = new ArrayList<>();
        for (Map.Entry<String, McpSyncClient> entry : clients.entrySet()) {
            String name = entry.getKey();
            if ("connected".equals(statusMap.get(name))) {
                try {
                    for (McpSchema.Tool tool : entry.getValue().listTools().tools()) {
                        String rtName = sanitize(name) + "_" + sanitize(tool.name());
                        result.add(new McpToolCallback(name, entry.getValue(), tool, rtName,
                                clients, reconnectManager::handleRuntimeDisconnect));
                    }
                } catch (Exception e) {
                    log.warn("Failed to get tools for MCP client {}: {}", name, e.getMessage());
                }
            }
        }
        return result;
    }

    /** 列出所有客户端的完整状态信息 — 包含工具/提示/资源名称列表 */
    List<McpClientInfo> listClients() {
        List<McpClientInfo> result = new ArrayList<>();
        Map<String, McpConfig> configs = AgentRTProp.INSTANCE.getMcp();
        if (configs != null) {
            for (Map.Entry<String, McpConfig> entry : configs.entrySet()) {
                String name = entry.getKey();
                McpConfig config = entry.getValue();
                String status = statusMap.getOrDefault(name, config.isEnabled() ? "disconnected" : "disabled");
                McpSyncClient client = clients.get(name);
                List<String> tools = List.of(), prompts = List.of(), resources = List.of();
                if (client != null && "connected".equals(status)) {
                    try {
                        tools = client.listTools().tools().stream().map(McpSchema.Tool::name).collect(Collectors.toList());
                        prompts = client.listPrompts().prompts().stream().map(McpSchema.Prompt::name).collect(Collectors.toList());
                        resources = client.listResources().resources().stream().map(McpSchema.Resource::name).collect(Collectors.toList());
                    } catch (Exception e) {
                        log.warn("Failed to list capabilities for MCP client {}: {}", name, e.getMessage());
                    }
                }
                result.add(new McpClientInfo(name, config.getType(), status, config.getUrl(),
                        McpClientService.configToMap(config), tools, prompts, resources));
            }
        }
        return result;
    }

    /** 清理名称中的非字母数字字符 — 替换为下划线，确保工具 key 格式安全 */
    private static String sanitize(String name) {
        return name.replaceAll("[^a-zA-Z0-9]", "_");
    }
}