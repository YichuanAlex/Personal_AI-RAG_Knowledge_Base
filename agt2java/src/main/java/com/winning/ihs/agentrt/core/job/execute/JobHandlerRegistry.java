package com.winning.ihs.agentrt.core.job.execute;

import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Component
public class JobHandlerRegistry {

    private final Map<String, JobHandler> handlers = new HashMap<>();

    public JobHandlerRegistry(List<JobHandler> handlerList) {
        for (JobHandler h : handlerList) {
            handlers.put(h.handlerName(), h);
        }
    }

    public Optional<JobHandler> get(String name) {
        return Optional.ofNullable(handlers.get(name));
    }

    public boolean contains(String name) {
        return handlers.containsKey(name);
    }
}
