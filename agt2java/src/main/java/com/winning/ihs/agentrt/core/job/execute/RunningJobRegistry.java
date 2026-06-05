package com.winning.ihs.agentrt.core.job.execute;

import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Future;

@Component
public class RunningJobRegistry {

    private final Map<String, Future<?>> futures = new ConcurrentHashMap<>();

    public void register(String todoId, Future<?> future) {
        futures.put(todoId, future);
    }

    public void unregister(String todoId) {
        futures.remove(todoId);
    }

    public void cancel(String todoId) {
        Future<?> f = futures.get(todoId);
        if (f != null) {
            f.cancel(true);
        }
    }
}
