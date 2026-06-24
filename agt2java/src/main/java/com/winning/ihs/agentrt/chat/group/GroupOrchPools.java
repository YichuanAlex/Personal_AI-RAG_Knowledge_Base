package com.winning.ihs.agentrt.chat.group;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

/** 群组 direct 编排器共享线程池 — 调度与 LLM 执行隔离 */
final class GroupOrchPools {

    private static final int POOL_SIZE = 5;

    static final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(POOL_SIZE, r -> {
        Thread t = new Thread(r, "group-orch-scheduler");
        t.setDaemon(true);
        return t;
    });

    static final ExecutorService executionExecutor = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "group-orch-exec");
        t.setDaemon(true);
        return t;
    });

    private GroupOrchPools() { }
}
