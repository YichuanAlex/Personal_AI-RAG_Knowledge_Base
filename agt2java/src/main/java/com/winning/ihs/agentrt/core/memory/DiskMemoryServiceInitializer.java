package com.winning.ihs.agentrt.core.memory;

import com.winning.ihs.agentrt.base.service.MemoryService;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.MemoryConfig;
import com.winning.ihs.agentrt.core.project.Storage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;

/**
 * Disk 模式记忆初始化器 — 与 {@link MemoryServiceInitializer} 互斥。
 *
 * <p>仅在 {@code agentrtDataSource} bean 不存在（即 Disk 模式）时生效，
 * 创建 {@link DiskMemoryStore} 并初始化 {@link MemoryService}。</p>
 *
 * <p>Disk 模式下记忆以 JSON 文件存储在 Storage 根目录的 {@code memory/} 子目录下，
 * 向量搜索在内存中计算 cosine similarity，文本搜索基于关键词匹配。</p>
 */
@Component
@ConditionalOnMissingBean(name = "agentrtDataSource")
public class DiskMemoryServiceInitializer {
    private static final Logger log = LoggerFactory.getLogger(DiskMemoryServiceInitializer.class);

    @PostConstruct
    void init() {
        // 不在 DB 模式下初始化（双重保险）
        if (!Storage.isDisk()) {
            log.info("DiskMemoryServiceInitializer skipped: not in disk mode");
            return;
        }

        try {
            MemoryStore store = new DiskMemoryStore();
            MemoryConfig config = AgentRTProp.INSTANCE != null ? AgentRTProp.INSTANCE.getMemory() : new MemoryConfig();
            MemoryService svc = new MemoryService();
            svc.init(store, config);
            log.info("MemoryService initialized with DiskMemoryStore");
        } catch (Exception e) {
            log.error("Failed to initialize MemoryService with DiskMemoryStore: {}", e.getMessage());
        }
    }
}
