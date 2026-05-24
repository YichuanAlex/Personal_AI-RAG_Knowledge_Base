package com.winning.ihs.agentrt.base.utils;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * CompletableFuture 超时与竞态封装。
 * Mirrors TS Timeout.ts 1:1.
 */
public class Timeout {

    private static final Logger log = LoggerFactory.getLogger(Timeout.class);

    // 单线程定时调度器（守护线程，进程退出时自动终止）
    private static final ScheduledExecutorService scheduler =
            java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "timeout-scheduler");
                t.setDaemon(true);
                return t;
            });

    /**
     * 在 `ms` 毫秒内未完成则拒绝；先完成的一方会取消定时器。
     *
     * @param future 被包装的 CompletableFuture
     * @param ms     超时毫秒数
     * @throws 超时时抛出带明确文案的 RuntimeException
     */
    public static <T> CompletableFuture<T> withTimeout(CompletableFuture<T> future, long ms) {
        CompletableFuture<T> timeoutFuture = new CompletableFuture<>();

        ScheduledFuture<?> scheduled = scheduler.schedule(() -> {
            timeoutFuture.completeExceptionally(
                    new RuntimeException("Operation timed out after " + ms + "ms"));
        }, ms, TimeUnit.MILLISECONDS);

        future.whenComplete((result, error) -> {
            scheduled.cancel(false);
            if (error != null) {
                timeoutFuture.completeExceptionally(error);
            } else {
                timeoutFuture.complete(result);
            }
        });

        return timeoutFuture;
    }

    /** 便捷别名：withPromise = withTimeout（对齐 TS export const withTimeout = Timeout.withPromise） */
    public static <T> CompletableFuture<T> withPromise(CompletableFuture<T> promise, long ms) {
        return withTimeout(promise, ms);
    }
}