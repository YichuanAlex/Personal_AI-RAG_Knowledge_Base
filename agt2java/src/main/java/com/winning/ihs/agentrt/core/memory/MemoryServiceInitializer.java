package com.winning.ihs.agentrt.core.memory;

import com.winning.ihs.agentrt.base.mapper.MapperHolder;
import com.winning.ihs.agentrt.base.service.MemoryService;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.MemoryConfig;
import com.winning.ihs.agentrt.core.memory.store.PgMemoryStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;

@Component
@ConditionalOnBean(name = "agentrtDataSource")
public class MemoryServiceInitializer {
    private static final Logger log = LoggerFactory.getLogger(MemoryServiceInitializer.class);

    @PostConstruct
    void init() {
        try {
            if (MapperHolder.INSTANCE == null || MapperHolder.INSTANCE.memoryMapper == null) {
                log.warn("MemoryMapper not available, MemoryService not initialized");
                return;
            }
            MemoryStore store = new PgMemoryStore(MapperHolder.INSTANCE.memoryMapper);
            MemoryConfig config = AgentRTProp.INSTANCE != null ? AgentRTProp.INSTANCE.getMemory() : new MemoryConfig();
            MemoryService svc = new MemoryService();
            svc.init(store, config);
            log.info("MemoryService initialized with PgMemoryStore");
        } catch (Exception e) {
            log.error("Failed to initialize MemoryService: {}", e.getMessage());
        }
    }
}
