package com.winning.ihs.agentrt.core.memory.job;

import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.base.service.EmbeddingService;
import com.winning.ihs.agentrt.base.service.MemoryService;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.MemoryConfig;
import com.winning.ihs.agentrt.job.execute.ExecutionContext;
import com.winning.ihs.agentrt.job.execute.JobHandler;
import com.winning.ihs.agentrt.job.execute.JobResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class MemoryMaintainJob implements JobHandler {
    private static final Logger log = LoggerFactory.getLogger(MemoryMaintainJob.class);

    @Override
    public String handlerName() { return "memory.maintain"; }

    @Override
    public JobResult execute(ExecutionContext ctx) {
        if (MemoryService.INSTANCE == null) return JobResult.fail("MemoryService not initialized");

        MemoryConfig.MaintainConfig cfg = AgentRTProp.INSTANCE.getMemory().getJobs().getMaintain();
        if (!cfg.isEnabled()) return JobResult.success("MemoryMaintainJob disabled");

        log.info("MemoryMaintainJob started");
        try {
            // 1. 衰减 + 归档
            int decayArchived = MemoryService.INSTANCE.decayAndArchive();

            // 2. 去重
            int deduped = runDeduplication(cfg.getDeduplicationThreshold());

            // 3. 补 embedding
            int backfilled = backfillEmbeddings();

            // 4. 确保向量索引存在
            MemoryService.INSTANCE.getStore().ensureEmbeddingIndex();

            String summary = String.format("decay/archive=%d, dedup=%d, backfill=%d, index=ensured", decayArchived, deduped, backfilled);
            log.info("MemoryMaintainJob completed: {}", summary);
            return JobResult.success("MemoryMaintainJob: " + summary);
        } catch (Exception e) {
            log.error("MemoryMaintainJob failed: {}", e.getMessage());
            return JobResult.fail(e.getMessage());
        }
    }

    /**
     * 去重：遍历所有有 ACTIVE 记忆的分组，pairwise cosine > 阈值 → 归档较旧的
     * Spec §5.4：「按 user_id + workspace_scope + memory_type 分组，pairwise cosine similarity > 0.95」
     */
    private int runDeduplication(double threshold) {
        int deduped = 0;
        try {
            List<String[]> groups = MemoryService.INSTANCE.getStore().findAllActiveWorkspaceGroups();
            for (String[] group : groups) {
                String userId = group[0];
                String scope = group[1];
                deduped += MemoryService.INSTANCE.deduplicate(userId, scope);
            }
        } catch (Exception e) {
            log.warn("Deduplication failed: {}", e.getMessage());
        }
        return deduped;
    }

    /**
     * 补 embedding：扫描 embedding IS NULL 的记录，调用 EmbeddingService 补生成
     */
    private int backfillEmbeddings() {
        int backfilled = 0;
        try {
            List<Memory> nulls = MemoryService.INSTANCE.getStore().findNullEmbedding(100);
            for (Memory m : nulls) {
                try {
                    float[] embedding = EmbeddingService.INSTANCE.embed(m.getContent());
                    if (embedding != null && embedding.length > 0) {
                        m.setEmbeddingVector(embedding);
                        MemoryService.INSTANCE.getStore().update(m);
                        backfilled++;
                    }
                } catch (Exception e) {
                    log.warn("Backfill embedding for memory {} failed: {}", m.getId(), e.getMessage());
                }
            }
        } catch (Exception e) {
            log.warn("Embedding backfill failed: {}", e.getMessage());
        }
        if (backfilled > 0) {
            log.info("Backfilled {} embeddings", backfilled);
        }
        return backfilled;
    }
}
