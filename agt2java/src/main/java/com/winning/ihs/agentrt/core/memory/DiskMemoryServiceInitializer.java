package com.winning.ihs.agentrt.core.memory;

import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.base.service.MemoryService;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.MemoryConfig;
import com.winning.ihs.agentrt.core.project.Storage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;
import java.util.List;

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
            // 自动迁移旧目录结构到新的按类型分层结构
            migrateOldDirectoryStructure();
            log.info("MemoryService initialized with DiskMemoryStore");
        } catch (Exception e) {
            log.error("Failed to initialize MemoryService with DiskMemoryStore: {}", e.getMessage());
        }
    }

    /**
     * 自动迁移旧目录结构到新的按类型分层结构。
     *
     * <p>旧结构：memory/{userId}/{id}.json（key 长度 3）
     * 新结构：memory/{userId}/{type}/{id}.json（key 长度 4）</p>
     *
     * <p>扫描 memory/ 下的所有 key，检测长度为 3 的旧格式 key，
     * 读取文件 → 确定 type → 写入新路径 → 删除旧文件。</p>
     */
    private void migrateOldDirectoryStructure() {
        try {
            List<String[]> allKeys = Storage.list(new String[]{"memory"});
            int migrated = 0;
            for (String[] k : allKeys) {
                // 旧格式 key 长度 3: ["memory", userId, memoryId]
                // 新格式 key 长度 4: ["memory", userId, typeString, memoryId]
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
