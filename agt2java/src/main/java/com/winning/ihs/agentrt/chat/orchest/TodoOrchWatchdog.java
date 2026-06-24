package com.winning.ihs.agentrt.chat.orchest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * 看门狗：发现编排器停摆（推进任务丢失 / LLM 请求挂起）并自愈或告警。
 * 使用独立调度器，避免业务池被 LLM 占满时看门狗无法运行。
 */
final class TodoOrchWatchdog {

    private static final Logger log = LoggerFactory.getLogger(TodoOrchWatchdog.class);

    private static final long INTERVAL_MS = 30_000;
    private static final long STALL_MS = 90_000;
    private static final long BUSY_WARN_MS = 360_000;
    private static final int MAX_RECOVERIES = 3;

    private final TodoOrchContext ctx;
    private final TodoOrchHost host;

    private volatile ScheduledFuture<?> future;
    private volatile int recoveries;

    TodoOrchWatchdog(TodoOrchContext ctx, TodoOrchHost host) {
        this.ctx = ctx;
        this.host = host;
    }

    void start() {
        stop();
        recoveries = 0;
        ctx.lastProgressAt = System.currentTimeMillis();
        future = TodoOrchPools.watchdogScheduler.scheduleWithFixedDelay(() -> {
            try {
                check();
            } catch (Throwable t) {
                log.warn("Orchestrator watchdog error for session {}: {}", ctx.sessionId, t.getMessage());
            }
        }, INTERVAL_MS, INTERVAL_MS, TimeUnit.MILLISECONDS);
    }

    void stop() {
        ScheduledFuture<?> f = future;
        if (f != null) {
            f.cancel(false);
            future = null;
        }
    }

    private void check() {
        if (ctx.state != TodoOrchState.RUNNING) {
            stop();
            return;
        }
        long idleMs = System.currentTimeMillis() - ctx.lastProgressAt;
        if (TodoOrchSupport.isSessionBusy(ctx.sessionId)) {
            if (idleMs > BUSY_WARN_MS) {
                log.warn("Orchestrator watchdog: session {} busy {}ms without progress at runIndex {} (suspected hung LLM/tool request)",
                        ctx.sessionId, idleMs, ctx.runIndex);
            }
            return;
        }
        if (idleMs <= STALL_MS) {
            return;
        }
        if (recoveries < MAX_RECOVERIES) {
            recoveries++;
            log.warn("Orchestrator watchdog: session {} stalled {}ms at runIndex {}, re-submitting advance (recovery {}/{})",
                    ctx.sessionId, idleMs, ctx.runIndex, recoveries, MAX_RECOVERIES);
            ctx.lastProgressAt = System.currentTimeMillis();
            TodoOrchPools.scheduler.submit(host::advanceToNext);
        } else {
            log.warn("Orchestrator watchdog: session {} stalled beyond {} recoveries at runIndex {}, pausing for manual resume",
                    ctx.sessionId, MAX_RECOVERIES, ctx.runIndex);
            host.pauseOrchestrator("watchdog_stalled");
        }
    }
}
