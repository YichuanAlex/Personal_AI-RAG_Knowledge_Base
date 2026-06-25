package com.winning.ihs.agentrt.auto.configure;

import com.winning.ihs.agentrt.base.mapper.MemoryMapper;
import com.winning.ihs.agentrt.base.service.MemoryService;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.MemoryConfig;
import com.winning.ihs.agentrt.core.memory.MemoryStore;
import com.winning.ihs.agentrt.core.memory.PgMemoryStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.DependsOn;

/**
 * 在线（PG）模式：{@code agentrt.store=db} 且存在 {@code agentrtDataSource} 时，
 * 将 {@link MemoryService} 注册为 Spring Bean（对齐原 {@code MemoryServiceInitializer}）。
 */
@AutoConfiguration(after = AgentRTMyBatisConfiguration.class)
@Conditional(AgentRTDbStoreCondition.class)
@ConditionalOnProperty(prefix = "agentrt", name = "enabled", havingValue = "true", matchIfMissing = true)
@ConditionalOnBean(name = "agentrtDataSource")
public class MemoryServiceAutoConfiguration {

    private static final Logger log = LoggerFactory.getLogger(MemoryServiceAutoConfiguration.class);

    @Bean(name = "memoryService")
    @DependsOn("mapperHolder")
    public MemoryService memoryService(MemoryMapper memoryMapper) {
        MemoryStore store = new PgMemoryStore(memoryMapper);
        MemoryConfig config = AgentRTProp.INSTANCE != null ? AgentRTProp.INSTANCE.getMemory() : new MemoryConfig();
        MemoryService svc = new MemoryService();
        svc.init(store, config);
        log.info("MemoryService bean initialized with PgMemoryStore");
        return svc;
    }
}
