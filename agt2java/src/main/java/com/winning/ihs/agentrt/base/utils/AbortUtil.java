package com.winning.ihs.agentrt.base.utils;

import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Abort 工具 — 对齐 TS AbortUtil.ts 1:1。
 *
 * 方法：after(ms)、afterAny(ms, ...signals)
 * TS 还导出 abortAfter = AbortUtil.after、abortAfterAny = AbortUtil.afterAny
 *
 * Java 适配：使用 AtomicBoolean 作为中断标志 + Timer 实现超时。
 */
public class AbortUtil {

    /**
     * 创建指定毫秒数后自动中断的 AbortController — 对齐 TS AbortUtil.after(ms)。
     *
     * 返回 { controller, signal, clearTimeout }
     * Java 中使用 AtomicBoolean 作为中断标志 + ScheduledExecutorService 实现超时。
     */
    public static AbortResult after(long ms) {
        AtomicBoolean aborted = new AtomicBoolean(false);
        java.util.concurrent.ScheduledExecutorService scheduler =
                java.util.concurrent.Executors.newSingleThreadScheduledExecutor();

        java.util.concurrent.ScheduledFuture<?> future = scheduler.schedule(() -> {
            aborted.set(true);
            scheduler.shutdown();
        }, ms, java.util.concurrent.TimeUnit.MILLISECONDS);

        return new AbortResult(
                aborted,
                () -> {
                    future.cancel(false);
                    scheduler.shutdown();
                }
        );
    }

    /**
     * 组合超时信号与任意数量的外部中断信号 — 对齐 TS AbortUtil.afterAny(ms, ...signals)。
     *
     * 返回 { signal, clearTimeout }
     * 任何一个信号中断时，组合信号也会中断。
     */
    public static AbortAnyResult afterAny(long ms, AtomicBoolean... signals) {
        AtomicBoolean combined = new AtomicBoolean(false);
        java.util.concurrent.ScheduledExecutorService scheduler =
                java.util.concurrent.Executors.newSingleThreadScheduledExecutor();

        // 外部信号监控池 — 无外部信号时为 null，避免凭空创建线程池
        final java.util.concurrent.ScheduledExecutorService monitor =
                (signals != null && signals.length > 0)
                        ? java.util.concurrent.Executors.newSingleThreadScheduledExecutor()
                        : null;

        // Set up timeout — 超时触发时必须同时关闭 monitor，否则其轮询线程会永久残留（每次调用泄露 1 个线程）
        java.util.concurrent.ScheduledFuture<?> future = scheduler.schedule(() -> {
            combined.set(true);
            scheduler.shutdown();
            if (monitor != null) monitor.shutdown();
        }, ms, java.util.concurrent.TimeUnit.MILLISECONDS);

        // Monitor external signals (polling approach — Java has no AbortSignal.any equivalent)
        if (monitor != null) {
            monitor.scheduleAtFixedRate(() -> {
                if (signals == null) return;
                for (AtomicBoolean sig : signals) {
                    if (sig.get()) {
                        combined.set(true);
                        future.cancel(false);
                        scheduler.shutdown();
                        monitor.shutdown();
                        return;
                    }
                }
            }, 0, 50, java.util.concurrent.TimeUnit.MILLISECONDS);
        }

        // clearTimeout 路径同样必须关闭 monitor，覆盖调用方主动取消的场景
        Runnable clearTimeout = () -> {
            future.cancel(false);
            scheduler.shutdown();
            if (monitor != null) monitor.shutdown();
        };

        return new AbortAnyResult(combined, clearTimeout);
    }

    // ===== 结果类型 =====

    /**
     * after() 的返回结果 — 对齐 TS return { controller, signal, clearTimeout }。
     * Java 中 controller 和 signal 均为 AtomicBoolean（中断标志）。
     */
    public static class AbortResult {
        public final AtomicBoolean controller;
        public final AtomicBoolean signal;
        public final Runnable clearTimeout;

        public AbortResult(AtomicBoolean controller, Runnable clearTimeout) {
            this.controller = controller;
            this.signal = controller;
            this.clearTimeout = clearTimeout;
        }

        /** 判断是否已被中断 */
        public boolean isAborted() {
            return signal.get();
        }
    }

    /**
     * afterAny() 的返回结果 — 对齐 TS return { signal, clearTimeout }。
     */
    public static class AbortAnyResult {
        public final AtomicBoolean signal;
        public final Runnable clearTimeout;

        public AbortAnyResult(AtomicBoolean signal, Runnable clearTimeout) {
            this.signal = signal;
            this.clearTimeout = clearTimeout;
        }

    }

    // ===== 便捷别名（对齐 TS abortAfter = AbortUtil.after） =====

    /** 便捷别名：abortAfter(ms) = after(ms) */
    public static AbortResult abortAfter(long ms) {
        return after(ms);
    }

    /** 便捷别名：abortAfterAny(ms, signals) = afterAny(ms, signals) */
    public static AbortAnyResult abortAfterAny(long ms, AtomicBoolean... signals) {
        return afterAny(ms, signals);
    }
}