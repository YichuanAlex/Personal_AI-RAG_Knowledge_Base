package com.winning.ihs.agentrt.core.mcpsdk;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.tools.base.AbstractAgentTool;
import com.winning.ihs.agentrt.tools.base.AgentToolSupport;
import com.winning.ihs.agentrt.core.config.McpConfig;
import com.winning.ihs.agentrt.mcp.server.BuiltinMcpToolBridge;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.DependsOn;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Collectors;

/**
 * MCP 对外门面 — 编排连接协调器与能力存储，自身负责 callTool / 熔断 / prompt 摘要。
 *
 * <pre>
 * McpClientService (facade)
 *   ├─ McpConnectionCoordinator  连接/断连/重连/定时状态同步
 *   ├─ McpConnectionStore        连接 + 工具缓存（唯一数据源）
 *   └─ McpConnectionManager      底层 transport
 * </pre>
 */
@Service
@DependsOn("dgspaceService")
public class McpClientService {

    private static final ObjectMapper JSON = new ObjectMapper();
    public static volatile McpClientService INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(McpClientService.class);

    private final McpConnectionStore store = new McpConnectionStore(this::handleRuntimeDisconnect);
    private final McpConnectionManager connectionManager = new McpConnectionManager(store.clientsView());
    private final McpConnectionCoordinator coordinator =
            new McpConnectionCoordinator(store, connectionManager);

    private final Map<String, McpCircuitBreaker> circuitBreakers = new ConcurrentHashMap<>();

    private static final ExecutorService MCP_CALL_EXECUTOR =
            Executors.newCachedThreadPool(r -> {
                Thread t = new Thread(r, "mcp-calltool");
                t.setDaemon(true);
                return t;
            });

    public McpClientService() {
        INSTANCE = this;
        coordinator.bindConnectInvoker(this::connect);
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        coordinator.scheduleConnectAll();
    }

    public void initAll() {
        coordinator.scheduleConnectAll();
    }

    public void scheduleConnect(String name, boolean bypassCooldown) {
        coordinator.scheduleConnect(name, bypassCooldown);
    }

    public boolean isServerConnected(String name) {
        return store.isConnected(name);
    }

    /** 对已连接服务做 listTools 健康探测（同步）。 */
    public boolean probeServerHealth(String name) {
        return coordinator.probeServerHealth(name);
    }

    public Set<String> filterConnectedServers(Collection<String> serverNames) {
        return store.filterConnected(serverNames);
    }

    static long resolveConnectCooldownMs(McpConfig config) {
        if (config != null && config.getCircuitBreaker() != null) {
            return Math.max(5_000, config.getCircuitBreaker().getCooldownMs());
        }
        return 60_000;
    }

    public McpClientInfo connect(String name) {
        return coordinator.connect(name);
    }

    public McpClientInfo disconnect(String name) {
        return coordinator.disconnect(name);
    }

    @SuppressWarnings("unchecked")
    public McpClientInfo addClient(String name, String type, Map<String, Object> config) {
        McpConfig mcpConfig = new McpConfig();
        mcpConfig.setType(type);
        mcpConfig.setEnabled(true);
        if ("local".equals(type)) {
            mcpConfig.setCommand((List<String>) config.getOrDefault("command", List.of()));
            mcpConfig.setEnvironment((Map<String, String>) config.getOrDefault("environment", Map.of()));
        } else if ("builtin".equals(type)) {
            // 内置 Java MCP —— 进程内直连，无需 url/command；environment 可选（内置 handler 运行时读）
            mcpConfig.setEnvironment((Map<String, String>) config.getOrDefault("environment", Map.of()));
            Object url = config.get("url");
            if (url instanceof String s && !s.isBlank()) {
                mcpConfig.setUrl(s);
            }
        } else {
            mcpConfig.setUrl((String) config.get("url"));
            mcpConfig.setHeaders((Map<String, String>) config.getOrDefault("headers", Map.of()));
        }
        AgentRTProp.INSTANCE.getMcp().put(name, mcpConfig);
        return connect(name);
    }

    public void removeClient(String name) {
        coordinator.removeClient(name);
        AgentRTProp.INSTANCE.getMcp().remove(name);
    }

    public List<McpToolInfo> getToolInfoList() {
        return store.listToolInfos();
    }

    public Optional<McpToolInfo> findTool(String toolKey) {
        if (toolKey == null || toolKey.isBlank()) {
            return Optional.empty();
        }
        for (McpToolInfo info : getToolInfoList()) {
            if (info.key().equals(toolKey) || info.originalName().equals(toolKey)) {
                return Optional.of(info);
            }
        }
        return Optional.empty();
    }

    public String help(String toolKey) {
        Optional<McpToolInfo> matched = findTool(toolKey);
        if (matched.isEmpty()) {
            return "Error: MCP tool '" + toolKey + "' not found. Use tool_search first.";
        }
        try {
            return JSON.writerWithDefaultPrettyPrinter()
                    .writeValueAsString(McpOperationHelp.buildHelp(matched.get()));
        } catch (Exception e) {
            return McpOperationHelp.formatText(matched.get());
        }
    }

    public McpSchema.CallToolResult callTool(String clientName, String toolName, Map<String, Object> arguments) {
        if (BuiltinMcpToolBridge.handles(clientName)) {
            return BuiltinMcpToolBridge.callTool(clientName, toolName, arguments);
        }

        McpCircuitBreaker breaker = getCircuitBreaker(clientName);
        if (breaker != null && !breaker.allowCall()) {
            throw new RuntimeException(breaker.getFailureMessage());
        }

        McpSyncClient client = store.client(clientName);
        if (client == null) {
            if (breaker != null) {
                breaker.recordFailure();
            }
            throw new IllegalArgumentException("MCP client not connected: " + clientName);
        }

        int timeoutMs = getToolTimeoutMs(clientName);
        try {
            McpSchema.CallToolResult result;
            if (timeoutMs > 0) {
                Future<McpSchema.CallToolResult> future = MCP_CALL_EXECUTOR.submit(() ->
                        client.callTool(new McpSchema.CallToolRequest(toolName, arguments)));
                try {
                    result = future.get(timeoutMs, TimeUnit.MILLISECONDS);
                } catch (TimeoutException e) {
                    future.cancel(true);
                    throw new McpTimeoutException(clientName, toolName, timeoutMs);
                } catch (InterruptedException e) {
                    future.cancel(true);
                    Thread.currentThread().interrupt();
                    throw new RuntimeException("MCP tool call interrupted: " + toolName, e);
                }
            } else {
                result = client.callTool(new McpSchema.CallToolRequest(toolName, arguments));
            }

            if (breaker != null) {
                breaker.recordSuccess();
            }
            return result;

        } catch (McpTimeoutException e) {
            if (breaker != null) {
                breaker.recordFailure();
            }
            log.warn("MCP tool {} timed out on server {} after {}ms", toolName, clientName, e.getTimeoutMs());
            throw new RuntimeException("MCP tool call timed out after " + e.getTimeoutMs()
                    + "ms: server=" + clientName + ", tool=" + toolName, e);

        } catch (Exception e) {
            if (breaker != null) {
                breaker.recordFailure();
            }
            log.error("Failed to call tool {} on MCP client {}: {}", toolName, clientName, e.getMessage());
            handleRuntimeDisconnect(clientName, e);
            throw new RuntimeException("MCP tool call failed: " + e.getMessage(), e);
        }
    }

    private int getToolTimeoutMs(String serverName) {
        McpConfig config = AgentRTProp.INSTANCE.getMcp() != null
                ? AgentRTProp.INSTANCE.getMcp().get(serverName) : null;
        return config != null ? config.getToolTimeoutMs() : 30000;
    }

    public List<String> listClientNames() {
        return store.listClientNames();
    }

    public List<McpClientInfo> listClients() {
        return store.listClients();
    }

    public int countToolsForServers(Collection<String> serverNames) {
        return store.countToolsForServers(serverNames);
    }

    public List<AbstractAgentTool> getAgentToolsForServers(Collection<String> serverNames) {
        return AgentToolSupport.fromCallbacks(store.getToolCallbacksForServers(serverNames));
    }

    public List<org.springframework.ai.tool.ToolCallback> getToolCallbacksForServers(Collection<String> serverNames) {
        return getAgentToolsForServers(serverNames).stream().map(AbstractAgentTool::toCallback).toList();
    }

    public List<AbstractAgentTool> getAgentTools() {
        return AgentToolSupport.fromCallbacks(store.getToolCallbacks());
    }

    public List<org.springframework.ai.tool.ToolCallback> getToolCallbacks() {
        return getAgentTools().stream().map(AbstractAgentTool::toCallback).toList();
    }

    public void handleRuntimeDisconnect(String name, Exception e) {
        coordinator.handleRuntimeDisconnect(name, e);
    }

    /** 定时任务入口 — 健康探测、快照刷新、拉起失联 MCP。 */
    public void syncMcpStatusAsync() {
        coordinator.syncMcpStatusAsync();
    }

    public void seedToolNamesForTest(String name, List<String> toolNames) {
        store.seedToolNamesForTest(name, toolNames);
    }

    public McpCircuitBreaker getCircuitBreaker(String serverName) {
        return circuitBreakers.computeIfAbsent(serverName, name -> {
            McpConfig config = AgentRTProp.INSTANCE.getMcp() != null
                    ? AgentRTProp.INSTANCE.getMcp().get(name) : null;
            int threshold = config != null && config.getCircuitBreaker() != null
                    ? config.getCircuitBreaker().getThreshold() : 3;
            long cooldownMs = config != null && config.getCircuitBreaker() != null
                    ? config.getCircuitBreaker().getCooldownMs() : 60_000;
            return new McpCircuitBreaker(name, threshold, cooldownMs);
        });
    }

    public String buildServerSummary(AgentInfo agent) {
        return buildServerCatalogSummary(agent) + buildServerUsageBlock();
    }

    @Deprecated
    public String buildServerSummary() {
        return buildServerSummary(null);
    }

    public String buildServerCatalogSummary(AgentInfo agent) {
        boolean zh = AgentRTProp.INSTANCE.isZh();
        StringBuilder sb = new StringBuilder("<mcp_servers>\n");
        List<McpClientInfo> clients = agent != null
                ? com.winning.ihs.agentrt.chat.tools.McpAgentScope.filterClients(agent, listClients())
                : listClients();
        for (McpClientInfo info : clients) {
            if ("connected".equals(info.getStatus())) {
                if (zh) {
                    sb.append(String.format("%s（%s）：%d 个工具 — %s%n",
                            info.getName(), info.getType(),
                            info.getTools() != null ? info.getTools().size() : 0,
                            summarizeServer(info)));
                } else {
                    sb.append(String.format("%s (%s): %d tools — %s%n",
                            info.getName(), info.getType(),
                            info.getTools() != null ? info.getTools().size() : 0,
                            summarizeServer(info)));
                }
            }
        }
        sb.append("</mcp_servers>\n");
        return sb.toString();
    }

    private String buildServerUsageBlock() {
        boolean zh = AgentRTProp.INSTANCE.isZh();
        StringBuilder sb = new StringBuilder("<mcp_usage>\n");
        if (zh) {
            sb.append("MCP 工具未全量注入（数量过多）。推荐流程：\n");
            sb.append("1. tool_search(query, family=mcp) → 返回 tool_key\n");
            sb.append("2. mcp_help(tool_key) → 查看 inputSchema 与 exampleArguments（mcp_call 前必调）\n");
            sb.append("3. mcp_call(tool_key=\"...\", arguments=\"{...}\") → 执行 MCP 工具\n");
        } else {
            sb.append("Individual MCP tools are NOT in your tool list (too many). Use this workflow:\n");
            sb.append("1. tool_search(query, family=mcp) → returns tool_key\n");
            sb.append("2. mcp_help(tool_key) → inputSchema + exampleArguments (required before mcp_call)\n");
            sb.append("3. mcp_call(tool_key=\"...\", arguments=\"{...}\") → executes the MCP tool\n");
        }
        sb.append("</mcp_usage>");
        return sb.toString();
    }

    private String summarizeServer(McpClientInfo info) {
        boolean zh = AgentRTProp.INSTANCE.isZh();
        if (info.getTools() == null || info.getTools().isEmpty()) {
            return zh ? "无可用工具" : "no tools available";
        }
        int show = Math.min(3, info.getTools().size());
        String examples = info.getTools().subList(0, show).toString();
        int total = info.getTools().size();
        if (zh) {
            return total + " 个工具" + (show < total ? "（示例 " + examples + "）" : " " + examples);
        }
        return total + " tools" + (show < total ? " (e.g. " + examples + ")" : " " + examples);
    }

    @PreDestroy
    public void destroy() {
        coordinator.shutdown();
    }

    void clearConnectStateForTest() {
        coordinator.clearConnectStateForTest();
    }

    public Map<String, McpSyncClient> getClients() {
        return store.clientsView();
    }

    public Map<String, String> getStatusMap() {
        return store.statusView();
    }

    public static Logger getLog() {
        return log;
    }

    public static void broadcast(String event, Map<String, Object> data) {
        if (GlobalBus.INSTANCE != null) {
            GlobalBus.INSTANCE.broadcast(event, data);
        }
    }

    static Map<String, Object> configToMap(McpConfig config) {
        Map<String, Object> map = new HashMap<>();
        map.put("type", config.getType());
        map.put("enabled", config.isEnabled());
        map.put("timeout", config.getTimeout());
        if (config.getUrl() != null) {
            map.put("url", config.getUrl());
        }
        if (!config.getCommand().isEmpty()) {
            map.put("command", config.getCommand());
        }
        if (!config.getEnvironment().isEmpty()) {
            map.put("environment", config.getEnvironment());
        }
        if (!config.getHeaders().isEmpty()) {
            map.put("headers", config.getHeaders());
        }
        map.put("toolTimeoutMs", config.getToolTimeoutMs());
        McpConfig.McpCircuitBreakerConfig cb = config.getCircuitBreaker();
        if (cb != null) {
            Map<String, Object> cbMap = new HashMap<>();
            cbMap.put("threshold", cb.getThreshold());
            cbMap.put("cooldownMs", cb.getCooldownMs());
            map.put("circuitBreaker", cbMap);
        }
        McpConfig.McpRetryConfig retry = config.getRetry();
        if (retry != null) {
            Map<String, Object> retryMap = new HashMap<>();
            retryMap.put("enabled", retry.isEnabled());
            retryMap.put("maxAttempts", retry.getMaxAttempts());
            retryMap.put("initialDelayMs", retry.getInitialDelayMs());
            retryMap.put("multiplier", retry.getMultiplier());
            retryMap.put("maxDelayMs", retry.getMaxDelayMs());
            map.put("retry", retryMap);
        }
        return map;
    }
}
