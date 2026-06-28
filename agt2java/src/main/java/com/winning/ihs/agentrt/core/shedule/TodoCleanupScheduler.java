package com.winning.ihs.agentrt.core.shedule;

import com.winning.ihs.agentrt.chat.resolve.BuiltinJobRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.winning.ihs.agentrt.sess.content.SessionTodo;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * 会话级 completed 待办延时物理删除调度器。
 * 当会话内全部待办均为 completed 后，自最近完成时间起 15s 到期，一次性清空该会话全部待办。
 */
@Component
public class TodoCleanupScheduler {

    public static final long COMPLETED_DELETE_DELAY_MS = 15_000L;

    private static final Logger log = LoggerFactory.getLogger(TodoCleanupScheduler.class);

    public static volatile TodoCleanupScheduler INSTANCE;

    private final ScheduledExecutorService scheduler =
            Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "todo-cleanup");
                t.setDaemon(true);
                return t;
            });

    private final ConcurrentHashMap<String, ScheduledFuture<?>> pending =
            new ConcurrentHashMap<>();

    public TodoCleanupScheduler() {
        INSTANCE = this;
    }

    @PostConstruct
    void init() {
        if (BuiltinJobRegistry.INSTANCE != null) {
            // 始终启用，无参数控制
            BuiltinJobRegistry.INSTANCE.registerInternal(
                    "internal.todo-cleanup", "event_driven", "on_todo_complete", true);
        }
    }

    public void scheduleSessionDeletion(String sessionId, long delayMs) {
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

    public void cancelSession(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return;
        ScheduledFuture<?> future = pending.remove(sessionId);
        if (future != null) {
            future.cancel(false);
        }
    }

    /** 测试清理：取消所有待执行的删除任务 */
    public void cancelAllForTest() {
        pending.values().forEach(f -> f.cancel(false));
        pending.clear();
    }

    @PreDestroy
    void destroy() {
        pending.values().forEach(f -> f.cancel(false));
        pending.clear();
        scheduler.shutdownNow();
    }
}