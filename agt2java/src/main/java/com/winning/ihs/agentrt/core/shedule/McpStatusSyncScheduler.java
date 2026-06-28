package com.winning.ihs.agentrt.core.shedule;

import com.winning.ihs.agentrt.chat.resolve.BuiltinJobRegistry;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.IntervalTask;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.springframework.stereotype.Component;

/**
 * MCP 状态同步定时任务 — 保证 UI / connector 看到的服务状态与真实连接一致。
 * <ul>
 *   <li>已连接：listTools 健康探测 + 工具快照刷新</li>
 *   <li>失联/失败：在冷却期外自动尝试重连</li>
 *   <li>重连中/连接中：仅刷新快照，不重复调度</li>
 * </ul>
 */
@Component
public class McpStatusSyncScheduler implements SchedulingConfigurer {

    private static final Logger log = LoggerFactory.getLogger(McpStatusSyncScheduler.class);
    private static final long SYNC_INTERVAL_MS = 60_000L;
    private static final long INITIAL_DELAY_MS = 30_000L;

    @Override
    public void configureTasks(ScheduledTaskRegistrar registrar) {
        boolean hasMcp = hasMcpConfigured();
        if (BuiltinJobRegistry.INSTANCE != null) {
            BuiltinJobRegistry.INSTANCE.registerInternal(
                    "internal.mcp-sync", "fixed_delay", "fixed_delay:60s", hasMcp);
        }
        if (!hasMcp) {
            log.info("MCP status sync scheduler skipped (no MCP servers configured)");
            return;
        }
        registrar.addFixedDelayTask(new IntervalTask(this::tick, SYNC_INTERVAL_MS, INITIAL_DELAY_MS));
        log.info("MCP status sync scheduler started (intervalMs={})", SYNC_INTERVAL_MS);
    }

    private static boolean hasMcpConfigured() {
        return AgentRTProp.INSTANCE.getMcp() != null && !AgentRTProp.INSTANCE.getMcp().isEmpty();
    }

    void tick() {
        if (McpClientService.INSTANCE == null) {
            return;
        }
        try {
            McpClientService.INSTANCE.syncMcpStatusAsync();
        } catch (Exception e) {
            log.warn("MCP status sync tick failed: {}", e.getMessage());
        }
    }
}
