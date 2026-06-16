package com.winning.ihs.agentrt.core.mcpsdk;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.McpConfig;
import com.winning.ihs.agentrt.core.shedule.McpReconnectManager;
import com.winning.ihs.agentrt.core.bundle.McpDgSpaceBootstrap;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;
import com.winning.ihs.agentrt.mcp.server.BuiltinMcpToolBridge;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Collectors;
import org.springframework.context.annotation.DependsOn;
import org.springframework.context.event.EventListener;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.stereotype.Service;
/**
 * MCP 客户端服务 — MCP 连接管理的核心服务类。
 * 负责初始化、连接、断开、添加、移除 MCP 服务端，以及聚合工具/提示/资源。
 * 使用 ConcurrentHashMap 维护客户端实例和状态映射，支持重连和断线检测。
 */
@Service
@DependsOn("bundleLifecycleConfig")
public class McpClientService {

    private static final ObjectMapper JSON = new ObjectMapper();
    /** 构造方法 — 初始化单例并创建子管理器 */
    public McpClientService() {
        INSTANCE = this;
        this.connectionManager = new McpConnectionManager(clients);
        this.reconnectManager = new McpReconnectManager(clients, statusMap, connectionManager);
        this.capabilityHub = new McpCapabilityHub(clients, statusMap, reconnectManager);
    }
    public static volatile McpClientService INSTANCE;           // 全局单例引用
    private static final Logger log = LoggerFactory.getLogger(McpClientService.class);
    private final Map<String, McpSyncClient> clients = new ConcurrentHashMap<>(); // 按名称索引的 MCP 客户端实例
    private final Map<String, String> statusMap = new ConcurrentHashMap<>();       // 按名称索引的连接状态字符串
    private final Map<String, McpCircuitBreaker> circuitBreakers = new ConcurrentHashMap<>(); // per-server 熔断器
    private final McpConnectionManager connectionManager;   // 连接管理器 — 处理底层连接操作
    private final McpReconnectManager reconnectManager;     // 重连管理器 — 处理断线重连逻辑
    private final McpCapabilityHub capabilityHub;         // 能力中枢 — 聚合工具/提示/资源 + 执行工具调用
    /** 后台连接线程池 — 启动与会话热路径均不阻塞请求线程 */
    private final ExecutorService connectExecutor =
            Executors.newCachedThreadPool(r -> {
                Thread t = new Thread(r, "mcp-connect");
                t.setDaemon(true);
                return t;
            });
    private final ConcurrentHashMap<String, Boolean> connectInFlight = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long> connectCooldownUntil = new ConcurrentHashMap<>();

    @PostConstruct
    public void init() {
        registerMcpFromDgSpace();
    }

    /** Web 容器就绪后再连 remote MCP，避免嵌入式同端口（如 mcpserver-mdt :8091/mcp）启动竞态。 */
    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        scheduleConnectAll();
    }

    /** 注册数字空间 MCP 并调度连接（显式 warm-up / 测试用）。 */
    public void initAll() {
        registerMcpFromDgSpace();
        scheduleConnectAll();
    }

    private void registerMcpFromDgSpace() {
        McpDgSpaceBootstrap.registerAllFromDgSpace();
    }

    /** 为所有已启用 MCP 调度后台连接（不阻塞调用线程）。 */
    private void scheduleConnectAll() {
        Map<String, McpConfig> mcpConfigs = AgentRTProp.INSTANCE.getMcp();
        if (mcpConfigs == null || mcpConfigs.isEmpty()) {
            log.info("No MCP servers configured");
            return;
        }
        for (Map.Entry<String, McpConfig> entry : mcpConfigs.entrySet()) {
            String name = entry.getKey();
            McpConfig config = entry.getValue();
            if (!config.isEnabled()) {
                statusMap.put(name, "disabled");
                log.info("MCP server {} is disabled", name);
                continue;
            }
            if ("connected".equals(statusMap.get(name))) {
                continue;
            }
            scheduleConnect(name, false);
        }
    }

    /**
     * 异步连接 MCP — 去重、冷却期内跳过，避免不可达服务拖慢启动或每轮对话。
     *
     * @param bypassCooldown 配置指纹变化等场景强制重连时传 true
     */
    public void scheduleConnect(String name, boolean bypassCooldown) {
        if (name == null || name.isBlank()) {
            return;
        }
        McpConfig config = AgentRTProp.INSTANCE.getMcp().get(name);
        if (config == null || !config.isEnabled()) {
            return;
        }
        if (!bypassCooldown) {
            Long until = connectCooldownUntil.get(name);
            if (until != null && System.currentTimeMillis() < until) {
                return;
            }
        }
        if (connectInFlight.putIfAbsent(name, Boolean.TRUE) != null) {
            return;
        }
        connectExecutor.submit(() -> {
            try {
                statusMap.put(name, "connecting");
                connect(name);
                if ("connected".equals(statusMap.get(name))) {
                    McpRuntimeRegistry.recordConnectedFingerprint(name);
                    log.info("MCP server {} connected in background", name);
                }
            } catch (Exception e) {
                String current = statusMap.get(name);
                if (!"connected".equals(current) && !"reconnecting".equals(current)) {
                    statusMap.put(name, "failed");
                }
                long cooldownMs = resolveConnectCooldownMs(config);
                connectCooldownUntil.put(name, System.currentTimeMillis() + cooldownMs);
                log.warn("Background MCP connect {} failed (cooldown {}ms): {}", name, cooldownMs, e.getMessage());
            } finally {
                connectInFlight.remove(name);
            }
        });
    }

    /** 指定 MCP server 是否已连接成功（仅 {@code connected} 状态为真）。 */
    public boolean isServerConnected(String name) {
        return name != null && !name.isBlank() && "connected".equals(statusMap.get(name));
    }

    /** 从候选 server 中筛出当前已连接的子集 — resolve 热路径仅处理这部分，未连接的不做 listTools。 */
    public Set<String> filterConnectedServers(Collection<String> serverNames) {
        if (serverNames == null || serverNames.isEmpty()) {
            return Set.of();
        }
        Set<String> connected = new HashSet<>();
        for (String name : serverNames) {
            if (isServerConnected(name)) {
                connected.add(name);
            }
        }
        return connected;
    }

    static long resolveConnectCooldownMs(McpConfig config) {
        if (config != null && config.getCircuitBreaker() != null) {
            return Math.max(5_000, config.getCircuitBreaker().getCooldownMs());
        }
        return 60_000;
    }
    /** 连接指定 MCP 服务端 — 根据类型选择本地或远程连接方式，失败时安排重连 */
    public McpClientInfo connect(String name) {
        McpConfig config = AgentRTProp.INSTANCE.getMcp().get(name);
        if (config == null) throw new IllegalArgumentException("MCP server not configured: " + name);
        reconnectManager.cancelReconnect(name);
        connectionManager.disconnectInternal(name);
        try {
            McpSyncClient client;
            if ("local".equals(config.getType())) {
                client = connectionManager.connectLocal(name, config);
            } else if ("remote".equals(config.getType())) {
                client = connectionManager.connectRemote(name, config);
            } else {
                throw new IllegalArgumentException("Unknown MCP server type: " + config.getType());
            }
            clients.put(name, client);
            statusMap.put(name, "connected");
            capabilityHub.invalidateToolCache(name);
            broadcast("mcp.connected", Map.of("name", name, "type", config.getType()));
            return buildClientInfo(name, client, config);
        } catch (Exception e) {
            McpConfig.McpRetryConfig retry = config.getRetry();
            if (retry != null && retry.isEnabled()) {
                statusMap.put(name, "reconnecting");
                reconnectManager.initReconnectState(name);
                reconnectManager.scheduleReconnect(name, config);
                broadcast("mcp.reconnecting", Map.of("name", name, "attempt", 0, "maxAttempts", retry.getMaxAttempts()));
                log.info("MCP server {} connect failed, scheduling reconnect", name);
                return new McpClientInfo(name, config.getType(), "reconnecting", config.getUrl(),
                        configToMap(config), List.of(), List.of(), List.of());
            }
            statusMap.put(name, "failed");
            log.error("Failed to connect MCP server {}: {}", name, e.getMessage());
            throw new RuntimeException("MCP connection failed: " + name, e);
        }
    }
    /** 断开指定 MCP 服务端 — 取消重连、关闭连接、标记为禁用 */
    public McpClientInfo disconnect(String name) {
        reconnectManager.cancelReconnect(name);           // 取消已有的重连任务
        connectionManager.disconnectInternal(name);        // 关闭并移除客户端连接
        capabilityHub.invalidateToolCache(name);
        statusMap.put(name, "disabled");
        broadcast("mcp.disconnected", Map.of("name", name));
        return new McpClientInfo(name, "disconnected", "disabled", null, Map.of(), List.of(), List.of(), List.of());
    }
    /** 动态添加新的 MCP 服务端 — 根据类型构造配置并立即连接 */
    @SuppressWarnings("unchecked")
    public McpClientInfo addClient(String name, String type, Map<String, Object> config) {
        McpConfig mcpConfig = new McpConfig();
        mcpConfig.setType(type);
        mcpConfig.setEnabled(true);
        if ("local".equals(type)) {
            mcpConfig.setCommand((List<String>) config.getOrDefault("command", List.of()));
            mcpConfig.setEnvironment((Map<String, String>) config.getOrDefault("environment", Map.of()));
        } else {
            mcpConfig.setUrl((String) config.get("url"));
            mcpConfig.setHeaders((Map<String, String>) config.getOrDefault("headers", Map.of()));
        }
        AgentRTProp.INSTANCE.getMcp().put(name, mcpConfig);
        return connect(name);
    }
    /** 移除 MCP 服务端 — 断开连接、删除配置、清除状态 */
    public void removeClient(String name) {
        reconnectManager.cancelReconnect(name);
        connectionManager.disconnectInternal(name);
        capabilityHub.invalidateToolCache(name);
        AgentRTProp.INSTANCE.getMcp().remove(name);
        statusMap.remove(name);
    }
    /** 聚合所有已连接客户端的工具列表 */
    public List<McpToolInfo> aggregateTools() { return capabilityHub.aggregateTools(); }
    /** 获取工具信息列表 — 供 mcp_search / tool_search 遍历搜索 */
    public List<McpToolInfo> getToolInfoList() { return capabilityHub.aggregateTools(); }

    /** 按 tool_key 或 originalName 查找 MCP 工具元数据 */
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

    /** 生成 mcp_help 详情 — JSON 优先，失败时回退纯文本 */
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
    /** 专用线程池 — 用于包裹 MCP callTool 以实现超时控制，避免阻塞调用线程 */
    private static final ExecutorService MCP_CALL_EXECUTOR =
            Executors.newCachedThreadPool(r -> {
                Thread t = new Thread(r, "mcp-calltool");
                t.setDaemon(true);
                return t;
            });

    /** 调用指定客户端的指定工具 — 含熔断器检查 + 超时保护，所有调用路径共享此保护 */
    public McpSchema.CallToolResult callTool(String clientName, String toolName, Map<String, Object> arguments) {
        // 内置 MCP 进程内直连，保留会话凭据上下文
        if (BuiltinMcpToolBridge.handles(clientName)) {
            return BuiltinMcpToolBridge.callTool(clientName, toolName, arguments);
        }
        // 1. 熔断器检查
        McpCircuitBreaker breaker = getCircuitBreaker(clientName);
        if (breaker != null && !breaker.allowCall()) {
            throw new RuntimeException(breaker.getFailureMessage());
        }

        McpSyncClient client = clients.get(clientName);
        if (client == null) {
            if (breaker != null) breaker.recordFailure();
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

            if (breaker != null) breaker.recordSuccess();
            return result;

        } catch (McpTimeoutException e) {
            if (breaker != null) breaker.recordFailure();
            log.warn("MCP tool {} timed out on server {} after {}ms",
                    toolName, clientName, e.getTimeoutMs());
            throw new RuntimeException("MCP tool call timed out after " + e.getTimeoutMs()
                    + "ms: server=" + clientName + ", tool=" + toolName, e);

        } catch (Exception e) {
            if (breaker != null) breaker.recordFailure();
            log.error("Failed to call tool {} on MCP client {}: {}", toolName, clientName, e.getMessage());
            reconnectManager.handleRuntimeDisconnect(clientName, e);
            throw new RuntimeException("MCP tool call failed: " + e.getMessage(), e);
        }
    }

    private int getToolTimeoutMs(String serverName) {
        McpConfig config = AgentRTProp.INSTANCE.getMcp() != null
                ? AgentRTProp.INSTANCE.getMcp().get(serverName) : null;
        return config != null ? config.getToolTimeoutMs() : 30000;
    }
    /** 聚合所有已连接客户端的提示列表 */
    public List<McpPromptInfo> aggregatePrompts() { return capabilityHub.aggregatePrompts(); }
    /** 聚合所有已连接客户端的资源列表 */
    public List<McpResourceInfo> aggregateResources() { return capabilityHub.aggregateResources(); }
    /** 列出所有已注册客户端名（无 RPC，仅供 server 名解析）。 */
    public List<String> listClientNames() { return capabilityHub.listClientNames(); }
    /** 列出所有客户端的完整状态信息 */
    public List<McpClientInfo> listClients() { return capabilityHub.listClients(); }
    /** 统计指定 server 的工具数（带缓存，供阈值判断）。 */
    public int countToolsForServers(java.util.Collection<String> serverNames) {
        return capabilityHub.countToolsForServers(serverNames);
    }
    /** 获取指定 server 的工具 Spring AI ToolCallback 包装 — 按 server 聚合，避免全量扫描。 */
    public List<org.springframework.ai.tool.ToolCallback> getToolCallbacksForServers(
            java.util.Collection<String> serverNames) {
        return capabilityHub.getToolCallbacksForServers(serverNames);
    }
    /** 获取所有工具的 Spring AI ToolCallback 包装 — 用于注入到 AI 模型 */
    public List<org.springframework.ai.tool.ToolCallback> getToolCallbacks() { return capabilityHub.getToolCallbacks(); }
    /** 处理运行时断线 — 由工具调用异常触发重连 */
    public void handleRuntimeDisconnect(String name, Exception e) {
        capabilityHub.invalidateToolCache(name);
        reconnectManager.handleRuntimeDisconnect(name, e);
    }
    /** 获取指定 server 的熔断器 — 按需创建，配置来自 McpConfig */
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
    /** 生成 server 概要文本 — 用于 System Prompt 注入（搜索模式下替代全量工具注入） */
    public String buildServerSummary(AgentInfo agent) {
        return buildServerCatalogSummary(agent) + buildServerUsageBlock();
    }

    /** @deprecated 使用 {@link #buildServerSummary(AgentInfo)} */
    @Deprecated
    public String buildServerSummary() {
        return buildServerSummary(null);
    }

    /** 仅 MCP server 目录概要（不含 workflow）— 仅包含 agent 可见 server */
    public String buildServerCatalogSummary(AgentInfo agent) {
        boolean zh = AgentRTProp.INSTANCE.isZh();
        StringBuilder sb = new StringBuilder("<mcp_servers>\n");
        List<McpClientInfo> clients = agent != null
                ? com.winning.ihs.agentrt.chat.tools.McpAgentScope.filterClients(
                        agent, listClients())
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
            sb.append("1. mcp_search(query=\"你需要的能力\") 或 tool_search(query) → 返回 tool_key\n");
            sb.append("2. mcp_help(tool_key) → 查看 inputSchema 与 exampleArguments（可选）\n");
            sb.append("3. mcp_call(tool_key=\"...\", arguments=\"{...}\") → 执行 MCP 工具\n");
        } else {
            sb.append("Individual MCP tools are NOT in your tool list (too many). Use this workflow:\n");
            sb.append("1. mcp_search(query=\"what you need\") or tool_search(query) → returns tool_key\n");
            sb.append("2. mcp_help(tool_key) → inputSchema + exampleArguments (optional)\n");
            sb.append("3. mcp_call(tool_key=\"...\", arguments=\"{...}\") → executes the MCP tool\n");
        }
        sb.append("</mcp_usage>");
        return sb.toString();
    }

    /** 生成单个 server 的简要描述 — 取前 3 个工具名作为示例 */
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
    /** Spring 生命周期回调 — 销毁时关闭所有客户端和重连调度器 */
    @PreDestroy
    public void destroy() {
        connectExecutor.shutdownNow();
        connectInFlight.clear();
        connectCooldownUntil.clear();
        reconnectManager.shutdown();
        clients.forEach((name, client) -> {
            try { client.closeGracefully(); } catch (Exception ex) { /* ignore */ }
        });
    }

    void clearConnectStateForTest() {
        connectInFlight.clear();
        connectCooldownUntil.clear();
    }
    public Map<String, McpSyncClient> getClients() { return clients; }
    public Map<String, String> getStatusMap() { return statusMap; }
    public static Logger getLog() { return log; }
    /** 通过 GlobalBus 广播 MCP 事件 — 连接/断开/重连等状态变更 */
    public static void broadcast(String event, Map<String, Object> data) {
        if (GlobalBus.INSTANCE != null) GlobalBus.INSTANCE.broadcast(event, data);
    }
    /** 将 McpConfig 转为扁平 Map — 用于构建 McpClientInfo 的 config 字段 */
    static Map<String, Object> configToMap(McpConfig config) {
        Map<String, Object> map = new HashMap<>();
        map.put("type", config.getType());
        map.put("enabled", config.isEnabled());
        map.put("timeout", config.getTimeout());
        if (config.getUrl() != null) map.put("url", config.getUrl());
        if (!config.getCommand().isEmpty()) map.put("command", config.getCommand());
        if (!config.getEnvironment().isEmpty()) map.put("environment", config.getEnvironment());
        if (!config.getHeaders().isEmpty()) map.put("headers", config.getHeaders());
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
    /** 构建客户端状态信息 — 查询工具/提示/资源列表并组装 McpClientInfo */
    private McpClientInfo buildClientInfo(String name, McpSyncClient client, McpConfig config) {
        List<String> tools = List.of();
        List<String> prompts = List.of();
        List<String> resources = List.of();
        try {
            tools = client.listTools().tools().stream().map(McpSchema.Tool::name).collect(Collectors.toList());
            prompts = client.listPrompts().prompts().stream().map(McpSchema.Prompt::name).collect(Collectors.toList());
            resources = client.listResources().resources().stream().map(McpSchema.Resource::name).collect(Collectors.toList());
        } catch (Exception e) {
            log.warn("Failed to list capabilities for MCP client {}: {}", name, e.getMessage());
        }
        return new McpClientInfo(name, config.getType(), "connected", config.getUrl(),
                configToMap(config), tools, prompts, resources);
    }
}