package com.winning.ihs.agentrt.core.shedule;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.McpConfig;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import com.winning.ihs.agentrt.core.mcpsdk.McpConnectionManager;
import io.modelcontextprotocol.client.McpSyncClient;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * MCP 重连管理器 — 处理 MCP 服务端断线后的自动重连逻辑。
 * 使用指数退避策略安排重连任务，支持最大重连次数限制。
 * 从 McpClientService 中提取的独立类，使用 ScheduledExecutorService 实现定时重连调度。
 */
public class McpReconnectManager {

    private static final Logger log = LoggerFactory.getLogger(McpReconnectManager.class);

    private final ScheduledExecutorService reconnectScheduler =
            Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "mcp-reconnect"); t.setDaemon(true); return t;
            });
    private final Map<String, ScheduledFuture<?>> reconnectTasks = new ConcurrentHashMap<>();
    private final Map<String, AtomicInteger> reconnectAttempts = new ConcurrentHashMap<>();

    private final Map<String, McpSyncClient> clients;
    private final Map<String, String> statusMap;
    private final McpConnectionManager connectionManager;

    public McpReconnectManager(Map<String, McpSyncClient> clients, Map<String, String> statusMap,
                        McpConnectionManager connectionManager) {
        this.clients = clients;
        this.statusMap = statusMap;
        this.connectionManager = connectionManager;
    }

    /**
     * 安排重连任务 — 使用指数退避延迟，达到最大重连次数后标记为失败。
     */
    public void scheduleReconnect(String name, McpConfig config) {
        McpConfig.McpRetryConfig retry = config.getRetry();
        if (retry == null || !retry.isEnabled()) return;

        int attempt = reconnectAttempts.getOrDefault(name, new AtomicInteger(0)).get();
        if (attempt >= retry.getMaxAttempts()) {
            statusMap.put(name, "failed");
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
        if (oldTask != null) oldTask.cancel(false);
    }

    /**
     * 执行重连尝试 — 由定时任务触发，根据服务端类型选择本地或远程连接。
     * 成功则清除重连状态并广播重连成功事件，失败则继续安排下一次重连。
     */
    private void attemptReconnect(String name, McpConfig config) {
        int attempt = reconnectAttempts.getOrDefault(name, new AtomicInteger(0)).incrementAndGet();
        McpConfig.McpRetryConfig retry = config.getRetry();
        log.info("MCP server {} reconnect attempt {}/{}", name, attempt, retry.getMaxAttempts());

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
            reconnectTasks.remove(name);
            reconnectAttempts.remove(name);

            McpClientService.broadcast("mcp.reconnected", Map.of(
                    "name", name, "type", config.getType(), "attempt", attempt));
            log.info("MCP server {} reconnected successfully on attempt {}", name, attempt);

        } catch (Exception e) {
            log.warn("MCP server {} reconnect attempt {} failed: {}", name, attempt, e.getMessage());
            McpClientService.broadcast("mcp.reconnecting", Map.of(
                    "name", name, "attempt", attempt, "maxAttempts", retry.getMaxAttempts()));
            scheduleReconnect(name, config);
        }
    }

    /**
     * 取消指定服务端的定时重连任务 — 在手动连接/断开/移除时调用。
     */
    public void cancelReconnect(String name) {
        ScheduledFuture<?> task = reconnectTasks.remove(name);
        if (task != null) task.cancel(false);
        reconnectAttempts.remove(name);
    }

    /**
     * 处理运行时断线 — 由工具聚合或工具调用异常触发，安排自动重连或标记为失败。
     */
    public void handleRuntimeDisconnect(String name, Exception e) {
        clients.remove(name);
        McpConfig config = AgentRTProp.INSTANCE.getMcp().get(name);
        if (config != null && config.getRetry() != null && config.getRetry().isEnabled()) {
            statusMap.put(name, "reconnecting");
            reconnectAttempts.put(name, new AtomicInteger(0));
            scheduleReconnect(name, config);
            McpClientService.broadcast("mcp.reconnecting", Map.of(
                    "name", name, "attempt", 0, "maxAttempts", config.getRetry().getMaxAttempts()));
        } else {
            statusMap.put(name, "failed");
        }
    }

    /**
     * 初始化重连状态 — 在首次连接失败时设置计数器为0。
     */
    public void initReconnectState(String name) {
        reconnectAttempts.put(name, new AtomicInteger(0));
    }

    /**
     * 关闭重连调度器并清理所有定时任务和计数器。
     */
    public void shutdown() {
        reconnectTasks.forEach((name, task) -> task.cancel(false));
        reconnectTasks.clear();
        reconnectAttempts.clear();
        reconnectScheduler.shutdown();
    }
}