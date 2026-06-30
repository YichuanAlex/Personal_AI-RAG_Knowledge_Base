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
        // 始终启用并注册定时任务：dgspace 的 MCP 服务在 ApplicationReadyEvent 之后才由
        // RuntimeAssetsLoader 加载（晚于 SchedulingConfigurer 阶段），启动早期 hasMcpConfigured()
        // 必为 false。若据此跳过注册，后续加载的 MCP 服务将永远得不到状态同步/重连。
        // scheduler 常驻，tick 内部动态判断有无 MCP 服务，无则空转（60s 一次判空，开销可忽略）。
        if (BuiltinJobRegistry.INSTANCE != null) {
            BuiltinJobRegistry.INSTANCE.registerInternal(
                    "internal.mcp-sync", "fixed_delay", "fixed_delay:60s", true);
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
        // 动态判断：dgspace 加载 MCP 服务后才有东西可同步；未加载时空转
        if (!hasMcpConfigured()) {
            return;
        }
        try {
            McpClientService.INSTANCE.syncMcpStatusAsync();
        } catch (Exception e) {
            log.warn("MCP status sync tick failed: {}", e.getMessage());
        }
    }
}
