package com.winning.ihs.agentrt.sess.content;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
    * 会话级 completed 待办延时物理删除调度器
    * 当会话内全部待办均为 completed 后，自最近完成时间起 15s 到期，一次性清空该会话全部待办
 */
public final class TodoDeletionScheduler {

    public static final long COMPLETED_DELETE_DELAY_MS = 15_000L;

    private static final Logger log = LoggerFactory.getLogger(TodoDeletionScheduler.class);

    private static final ScheduledExecutorService scheduler =
            java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "todo-deletion-scheduler");
                t.setDaemon(true);
                return t;
            });

    private static final ConcurrentHashMap<String, ScheduledFuture<?>> pending =
            new ConcurrentHashMap<>();

    private TodoDeletionScheduler() { }

    public static void scheduleSessionDeletion(String sessionId, long delayMs) {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        long safeDelay = Math.max(0L, delayMs);
        cancelSession(sessionId);
        ScheduledFuture<?> future = scheduler.schedule(() -> {
            try {
                SessionTodo.removeAllForSession(sessionId);
            } catch (Exception e) {
                log.warn("scheduled session todo deletion failed: sessionId={}, err={}",
                        sessionId, e.getMessage());
            } finally {
                pending.remove(sessionId);
            }
        }, safeDelay, TimeUnit.MILLISECONDS);
        pending.put(sessionId, future);
    }

    public static void cancelSession(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return;
        ScheduledFuture<?> future = pending.remove(sessionId);
        if (future != null) {
            future.cancel(false);
        }
    }

    /** 测试清理：取消所有待执行的删除任务 */
    static void cancelAllForTest() {
        pending.values().forEach(f -> f.cancel(false));
        pending.clear();
    }
}
