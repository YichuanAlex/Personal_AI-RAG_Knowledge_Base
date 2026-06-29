package com.winning.ihs.agentrt.core.mcpsdk;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.McpConfig;
import com.winning.ihs.agentrt.mcp.server.BuiltinMcpSvrRegistry;
import io.modelcontextprotocol.client.McpSyncClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * MCP 连接生命周期 — 建连/断连/指数退避重连/定时状态同步的唯一编排入口。
 */
final class McpConnectionCoordinator {

    private static final Logger log = LoggerFactory.getLogger(McpConnectionCoordinator.class);

    private final McpConnectionStore store;
    private final McpConnectionManager connectionManager;

    private final ExecutorService connectExecutor =
            Executors.newCachedThreadPool(r -> {
                Thread t = new Thread(r, "mcp-connect");
                t.setDaemon(true);
                return t;
            });
    private final ScheduledExecutorService reconnectScheduler =
            Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "mcp-reconnect");
                t.setDaemon(true);
                return t;
            });

    private final ConcurrentHashMap<String, Boolean> connectInFlight = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long> connectCooldownUntil = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, ScheduledFuture<?>> reconnectTasks = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, AtomicInteger> reconnectAttempts = new ConcurrentHashMap<>();

    private java.util.function.Function<String, McpClientInfo> connectInvoker;

    McpConnectionCoordinator(McpConnectionStore store, McpConnectionManager connectionManager) {
        this.store = store;
        this.connectionManager = connectionManager;
    }

    void bindConnectInvoker(java.util.function.Function<String, McpClientInfo> connectInvoker) {
        this.connectInvoker = connectInvoker;
    }

    void scheduleConnectAll() {
        Map<String, McpConfig> mcpConfigs = AgentRTProp.INSTANCE.getMcp();
        if (mcpConfigs == null || mcpConfigs.isEmpty()) {
            log.info("No MCP servers configured");
            return;
        }
        for (Map.Entry<String, McpConfig> entry : mcpConfigs.entrySet()) {
            String name = entry.getKey();
            McpConfig config = entry.getValue();
            if (!config.isEnabled()) {
                store.setDisabled(name);
                log.info("MCP server {} is disabled", name);
                continue;
            }
            if (store.isConnected(name)) {
                continue;
            }
            scheduleConnect(name, false);
        }
    }

    void scheduleConnect(String name, boolean bypassCooldown) {
        if (name == null || name.isBlank()) {
            return;
        }
        McpConfig config = AgentRTProp.INSTANCE.getMcp().get(name);
        if (config == null || !config.isEnabled()) {
            return;
        }
        if (bypassCooldown) {
            cancelReconnect(name);
        }
        if (!bypassCooldown) {
            Long until = connectCooldownUntil.get(name);
            if (until != null && System.currentTimeMillis() < until) {
                return;
            }
            // 已连接且非强制重连（配置变更）— 不要拆掉活连接
            if (store.isConnected(name)) {
                return;
            }
        }
        if (connectInFlight.putIfAbsent(name, Boolean.TRUE) != null) {
            return;
        }
        boolean alreadyConnected = store.isConnected(name);
        connectExecutor.submit(() -> {
            try {
                // 已连接时（如 token 变更触发重连）保持 connected，避免 UI 长时间显示 connecting + 0 工具
                if (!alreadyConnected) {
                    store.setConnecting(name);
                }
                McpClientInfo result = connectInvoker != null ? connectInvoker.apply(name) : connect(name);
                if (result != null && store.isConnected(name)) {
                    McpRuntimeRegistry.recordConnectedFingerprint(name, config);
                    log.info("MCP server {} connected in background", name);
                }
            } catch (Exception e) {
                String current = store.statusOf(name);
                if (!"connected".equals(current) && !"reconnecting".equals(current)) {
                    store.setFailed(name);
                }
                long cooldownMs = McpClientService.resolveConnectCooldownMs(config);
                connectCooldownUntil.put(name, System.currentTimeMillis() + cooldownMs);
                log.warn("Background MCP connect {} failed (cooldown {}ms): {}", name, cooldownMs, e.getMessage());
            } finally {
                connectInFlight.remove(name);
            }
        });
    }

    McpClientInfo connect(String name) {
        McpConfig config = AgentRTProp.INSTANCE.getMcp().get(name);
        if (config == null) {
            throw new IllegalArgumentException("MCP server not configured: " + name);
        }
        cancelReconnect(name);
        connectionManager.disconnectInternal(name);
        store.dropClient(name);
        try {
            McpSyncClient client = establishTransport(name, config);
            store.setConnected(name, client);
            store.onServerConnected(name);
            McpRuntimeRegistry.recordConnectedFingerprint(name, config);
            McpClientService.broadcast("mcp.connected", Map.of("name", name, "type", config.getType()));
            return store.getClientInfo(name);
        } catch (Exception e) {
            McpConfig.McpRetryConfig retry = config.getRetry();
            if (retry != null && retry.isEnabled()) {
                beginReconnecting(name, config);
                log.info("MCP server {} connect failed, scheduling reconnect", name);
                return new McpClientInfo(name, config.getType(), "reconnecting", config.getUrl(),
                        McpClientService.configToMap(config), List.of(), List.of(), List.of());
            }
            store.setFailed(name);
            log.error("Failed to connect MCP server {}: {}", name, e.getMessage());
            throw new RuntimeException("MCP connection failed: " + name, e);
        }
    }

    McpClientInfo disconnect(String name) {
        cancelReconnect(name);
        connectionManager.disconnectInternal(name);
        store.onServerDisconnected(name);
        store.setDisabled(name);
        McpClientService.broadcast("mcp.disconnected", Map.of("name", name));
        return store.getClientInfo(name);
    }

    void removeClient(String name) {
        cancelReconnect(name);
        connectionManager.disconnectInternal(name);
        store.onServerDisconnected(name);
        store.remove(name);
    }

    void handleRuntimeDisconnect(String name, Exception e) {
        if (!McpCapabilityReader.isLikelyTransportFailure(e)) {
            log.warn("MCP server {} runtime error (no reconnect): {}", name, e.getMessage());
            return;
        }
        connectionManager.disconnectInternal(name);
        store.invalidateToolCache(name);
        McpConfig config = AgentRTProp.INSTANCE.getMcp().get(name);
        if (config != null && config.getRetry() != null && config.getRetry().isEnabled()) {
            beginReconnecting(name, config);
        } else {
            store.setFailed(name);
        }
    }

    void runPeriodicStatusSync() {
        Map<String, McpConfig> configs = AgentRTProp.INSTANCE.getMcp();
        if (configs == null || configs.isEmpty()) {
            return;
        }

        for (Map.Entry<String, McpConfig> entry : configs.entrySet()) {
            String name = entry.getKey();
            McpConfig config = entry.getValue();

            if (!config.isEnabled()) {
                continue;
            }

            String currentStatus = store.statusOf(name);
            if (currentStatus == null) {
                currentStatus = "disconnected";
            }

            switch (currentStatus) {
                case "connected" -> syncConnectedServer(name);
                case "disconnected", "failed" -> scheduleConnect(name, false);
                default -> recoverOrphanedConnectState(name, config);
            }
        }
    }

    void syncMcpStatusAsync() {
        connectExecutor.submit(() -> {
            try {
                runPeriodicStatusSync();
            } catch (Exception ex) {
                log.warn("MCP periodic status sync failed: {}", ex.getMessage());
            }
        });
    }

    private void recoverOrphanedConnectState(String name, McpConfig config) {
        if (connectInFlight.containsKey(name) || reconnectTasks.containsKey(name)) {
            return;
        }
        String status = store.statusOf(name);
        if ("connecting".equals(status)) {
            log.warn("MCP server {} stuck in connecting without active task, rescheduling", name);
            scheduleConnect(name, false);
            return;
        }
        if ("reconnecting".equals(status) && config != null
                && config.getRetry() != null && config.getRetry().isEnabled()) {
            log.warn("MCP server {} stuck in reconnecting without active task, rescheduling", name);
            scheduleReconnect(name, config);
        }
    }

    boolean probeServerHealth(String name) {
        // builtin —— 进程内直连，健康度等于 registry 是否已注册
        if (BuiltinMcpSvrRegistry.isRegistered(name)) {
            return true;
        }
        McpSyncClient client = store.client(name);
        if (client == null) {
            return false;
        }
        try {
            McpCapabilityReader.listTools(client);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private void syncConnectedServer(String name) {
        // builtin —— 进程内直连，无 HTTP transport，client=null 为预期状态；
        // 工具集由 BuiltinMcpSvrRegistry 静态持有，无需 listTools 探测，缓存保持有效。
        if (BuiltinMcpSvrRegistry.isRegistered(name)) {
            return;
        }
        McpSyncClient client = store.client(name);
        if (client == null) {
            store.dropClient(name);
            store.invalidateToolCache(name);
            McpConfig config = AgentRTProp.INSTANCE.getMcp().get(name);
            if (config != null && config.getRetry() != null && config.getRetry().isEnabled()) {
                beginReconnecting(name, config);
            } else {
                store.setFailed(name);
            }
            return;
        }

        try {
            McpCapabilityReader.listTools(client);
            store.reloadTools(name);
        } catch (Exception e) {
            if (McpCapabilityReader.isLikelyTransportFailure(e)) {
                log.warn("MCP server {} health probe failed: {}", name, e.getMessage());
                handleRuntimeDisconnect(name, e);
            } else {
                log.warn("MCP server {} health probe non-fatal error: {}", name, e.getMessage());
            }
        }
    }

    private void beginReconnecting(String name, McpConfig config) {
        connectionManager.disconnectInternal(name);
        store.setReconnecting(name);
        store.invalidateToolCache(name);
        reconnectAttempts.putIfAbsent(name, new AtomicInteger(0));
        scheduleReconnect(name, config);
        McpConfig.McpRetryConfig retry = config.getRetry();
        McpClientService.broadcast("mcp.reconnecting", Map.of(
                "name", name,
                "attempt", 0,
                "maxAttempts", retry != null ? retry.getMaxAttempts() : 0));
    }

    private void scheduleReconnect(String name, McpConfig config) {
        McpConfig.McpRetryConfig retry = config.getRetry();
        if (retry == null || !retry.isEnabled()) {
            return;
        }

        int attempt = reconnectAttempts.getOrDefault(name, new AtomicInteger(0)).get();
        if (attempt >= retry.getMaxAttempts()) {
            store.setFailed(name);
            reconnectTasks.remove(name);
            reconnectAttempts.remove(name);
            McpClientService.broadcast("mcp.reconnect_failed", Map.of(
                    "name", name, "error", "Max retry attempts (" + retry.getMaxAttempts() + ") exhausted"));
            log.error("MCP server {} reconnect failed after {} attempts", name, retry.getMaxAttempts());
            return;
        }

        long delayMs = retry.getDelayForAttempt(attempt);
        ScheduledFuture<?> task = reconnectScheduler.schedule(
                () -> attemptReconnect(name, config), delayMs, TimeUnit.MILLISECONDS);
        ScheduledFuture<?> oldTask = reconnectTasks.put(name, task);
        if (oldTask != null) {
            oldTask.cancel(false);
        }
    }

    private void attemptReconnect(String name, McpConfig config) {
        McpConfig freshConfig = AgentRTProp.INSTANCE.getMcp().get(name);
        if (freshConfig == null || !freshConfig.isEnabled()) {
            cancelReconnect(name);
            store.setDisabled(name);
            return;
        }
        if (connectInFlight.putIfAbsent(name, Boolean.TRUE) != null) {
            scheduleReconnect(name, freshConfig);
            return;
        }
        try {
            int attempt = reconnectAttempts.getOrDefault(name, new AtomicInteger(0)).incrementAndGet();
            McpConfig.McpRetryConfig retry = freshConfig.getRetry();
            log.info("MCP server {} reconnect attempt {}/{}", name, attempt, retry.getMaxAttempts());

            connectionManager.disconnectInternal(name);
            store.dropClient(name);
            McpSyncClient client = establishTransport(name, freshConfig);
            store.setConnected(name, client);
            reconnectTasks.remove(name);
            reconnectAttempts.remove(name);

            store.onServerConnected(name);
            McpRuntimeRegistry.recordConnectedFingerprint(name, freshConfig);
            McpClientService.broadcast("mcp.reconnected", Map.of(
                    "name", name, "type", freshConfig.getType(), "attempt", attempt));
            log.info("MCP server {} reconnected successfully on attempt {}", name, attempt);

        } catch (Exception e) {
            int attempt = reconnectAttempts.getOrDefault(name, new AtomicInteger(0)).get();
            McpConfig.McpRetryConfig retry = freshConfig.getRetry();
            log.warn("MCP server {} reconnect attempt {} failed: {}", name, attempt, e.getMessage());
            McpClientService.broadcast("mcp.reconnecting", Map.of(
                    "name", name, "attempt", attempt, "maxAttempts", retry.getMaxAttempts()));
            scheduleReconnect(name, freshConfig);
        } finally {
            connectInFlight.remove(name);
        }
    }

    private void cancelReconnect(String name) {
        ScheduledFuture<?> task = reconnectTasks.remove(name);
        if (task != null) {
            task.cancel(false);
        }
        reconnectAttempts.remove(name);
    }

    McpSyncClient establishTransport(String name, McpConfig config) {
        if ("builtin".equals(config.getType())) {
            // 内置 Java MCP —— 进程内直连，不建 HTTP/stdio transport。
            // 工具由 BuiltinMcpSvrRegistry 持有，连接握手即视为成功（返回 null client）。
            if (!BuiltinMcpSvrRegistry.isRegistered(name)) {
                throw new IllegalStateException(
                        "Builtin MCP server not registered: " + name
                                + " (BuiltinMcpSvrConfigure 未注册该 id，检查 BuiltinMcpIds.ALL 与启动顺序)");
            }
            return null;
        }
        if ("local".equals(config.getType())) {
            return connectionManager.connectLocal(name, config);
        }
        if ("remote".equals(config.getType())) {
            return connectionManager.connectRemote(name, config);
        }
        throw new IllegalArgumentException("Unknown MCP server type: " + config.getType());
    }

    void shutdown() {
        connectExecutor.shutdownNow();
        reconnectTasks.forEach((name, task) -> task.cancel(false));
        reconnectTasks.clear();
        reconnectAttempts.clear();
        reconnectScheduler.shutdown();
        connectInFlight.clear();
        connectCooldownUntil.clear();
        for (String name : store.registeredNames()) {
            McpSyncClient client = store.client(name);
            if (client != null) {
                try {
                    client.closeGracefully();
                } catch (Exception ignored) {
                    // ignore
                }
            }
        }
        store.clientsView().clear();
    }

    void clearConnectStateForTest() {
        connectInFlight.clear();
        connectCooldownUntil.clear();
        reconnectTasks.clear();
        reconnectAttempts.clear();
    }

    ExecutorService connectExecutor() {
        return connectExecutor;
    }
}
