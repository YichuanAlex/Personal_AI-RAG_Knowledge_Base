package com.winning.ihs.agentrt.core.job.standalone;

import com.winning.ihs.agentrt.base.model.JobDef;

import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicLong;

/** standalone 模式内存待执行队列（无 PG）。 */
@Component
public class StandaloneJobQueue {

    public record QueuedJob(JobDef def, long fireAtMs) {}

    private final ConcurrentLinkedQueue<QueuedJob> queue = new ConcurrentLinkedQueue<>();
    private final AtomicLong seq = new AtomicLong();

    public void enqueue(JobDef def, long fireAtMs) {
        queue.add(new QueuedJob(def, fireAtMs));
    }

    public QueuedJob pollDue(long nowMs) {
        for (QueuedJob item : queue) {
            if (item.fireAtMs() <= nowMs && queue.remove(item)) {
                return item;
            }
        }
        return null;
    }

    public int size() {
        return queue.size();
    }

    public long nextSequence() {
        return seq.incrementAndGet();
    }
}
