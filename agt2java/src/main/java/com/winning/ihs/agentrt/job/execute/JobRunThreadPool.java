package com.winning.ihs.agentrt.job.execute;

import com.winning.ihs.agentrt.job.config.JobProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** 全局 Job 执行线程池 — DB {@link JobExecutor} 与 Disk Standalone 协调器共用。 */
@Component
@ConditionalOnProperty(prefix = "agentrt.job", name = "enabled", havingValue = "true")
public class JobRunThreadPool {

    private final ExecutorService pool;

    public JobRunThreadPool(JobProperties properties) {
        var ex = properties.getExecutor();
        this.pool = new ThreadPoolExecutor(
                ex.getCoreThreads(), ex.getMaxThreads(), 60L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(ex.getQueueCapacity()),
                r -> {
                    Thread t = new Thread(r, "agentrt-job-run");
                    t.setDaemon(true);
                    return t;
                },
                new ThreadPoolExecutor.CallerRunsPolicy());
    }

    public Future<?> submit(Runnable task) {
        return pool.submit(task);
    }
}
