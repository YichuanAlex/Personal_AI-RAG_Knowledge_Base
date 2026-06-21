package com.winning.ihs.agentrt.chat.orchest;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

/**
 * 编排器共享线程池 —— 调度、看门狗、LLM 执行刻意隔离，
 * 避免单会话 LLM 挂起占死调度池或看门狗。
 */
final class TodoOrchPools {

    private static final int ORCHESTRATOR_POOL_SIZE = 5;

    static final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(ORCHESTRATOR_POOL_SIZE, r -> {
        Thread t = new Thread(r, "todo-orchestrator");
        t.setDaemon(true);
        return t;
    });

    static final ScheduledExecutorService watchdogScheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "todo-orchestrator-watchdog");
        t.setDaemon(true);
        return t;
    });

    static final ExecutorService executionExecutor = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "todo-orchestrator-exec");
        t.setDaemon(true);
        return t;
    });

    private TodoOrchPools() { }
}
