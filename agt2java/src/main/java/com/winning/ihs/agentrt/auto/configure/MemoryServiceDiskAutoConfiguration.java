package com.winning.ihs.agentrt.auto.configure;

import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.base.service.MemoryService;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.MemoryConfig;
import com.winning.ihs.agentrt.core.memory.DiskMemoryStore;
import com.winning.ihs.agentrt.core.memory.MemoryStore;
import com.winning.ihs.agentrt.core.project.Storage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Conditional;

import java.util.List;

/**
 * 本地（Disk）模式：{@code agentrt.store=disk} 时将 {@link MemoryService} 注册为 Spring Bean
 * （对齐原 {@code DiskMemoryServiceInitializer}，与 {@link DiskJobApiImpl} 互斥策略一致）。
 */
@AutoConfiguration
@Conditional(AgentRTDiskStoreCondition.class)
@ConditionalOnProperty(prefix = "agentrt", name = "enabled", havingValue = "true", matchIfMissing = true)
@ConditionalOnMissingBean(name = "memoryService")
public class MemoryServiceDiskAutoConfiguration {

    private static final Logger log = LoggerFactory.getLogger(MemoryServiceDiskAutoConfiguration.class);

    @Bean(name = "memoryService")
    public MemoryService memoryService() {
        MemoryStore store = new DiskMemoryStore();
        MemoryConfig config = AgentRTProp.INSTANCE != null ? AgentRTProp.INSTANCE.getMemory() : new MemoryConfig();
        MemoryService svc = new MemoryService();
        svc.init(store, config);
        migrateOldDirectoryStructure();
        log.info("MemoryService bean initialized with DiskMemoryStore");
        return svc;
    }

    private static void migrateOldDirectoryStructure() {
        try {
            List<String[]> allKeys = Storage.list(new String[]{"memory"});
            int migrated = 0;
            for (String[] k : allKeys) {
                if (k.length == 3) {
                    try {
                        Memory m = Storage.read(k, Memory.class);
                        if (m != null && m.getType() != null) {
                            String[] newKey = new String[]{"memory", k[1], m.getType().name(), k[2]};
                            Storage.write(newKey, m);
                            Storage.remove(k);
                            migrated++;
                        }
                    } catch (Exception e) {
                        log.warn("Migration failed for key {}: {}", String.join("/", k), e.getMessage());
                    }
                }
            }
            if (migrated > 0) {
                log.info("Migrated {} memory files from old flat structure to new type-layered structure", migrated);
            }
        } catch (Exception e) {
            log.warn("Directory structure migration scan failed: {}", e.getMessage());
        }
    }
}
