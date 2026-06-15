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

            String summary = String.format("decay/archive=%d, dedup=%d, backfill=%d", decayArchived, deduped, backfilled);
            log.info("MemoryMaintainJob completed: {}", summary);
            return JobResult.success("MemoryMaintainJob: " + summary);
        } catch (Exception e) {
            log.error("MemoryMaintainJob failed: {}", e.getMessage());
            return JobResult.fail(e.getMessage());
        }
    }

    /**
     * 去重：扫描 ACTIVE 记忆，同 user+scope+type 下 embedding 相似度 > 阈值的对，归档较旧的
     */
    private int runDeduplication(double threshold) {
        int deduped = 0;
        try {
            // 获取所有有短期记忆的分组
            List<String[]> groups = MemoryService.INSTANCE.getStore().findDistinctWorkspaceGroups();
            for (String[] group : groups) {
                String userId = group[0];
                String scope = group[1];
                deduped += deduplicateGroup(userId, scope, threshold);
            }
            // 也处理用户级记忆（scope = ""）
            // 简化：用户级去重通过全量扫描完成
        } catch (Exception e) {
            log.warn("Deduplication failed: {}", e.getMessage());
        }
        return deduped;
    }

    private int deduplicateGroup(String userId, String scope, double threshold) {
        int deduped = 0;
        // 获取该分组所有 ACTIVE 记忆
        List<Memory> all = MemoryService.INSTANCE.getStore().findActiveShortTerm(userId, scope);
        if (all.size() < 2) return 0;

        // pairwise 比较（小规模，通常 < 20 条）
        for (int i = 0; i < all.size(); i++) {
            Memory a = all.get(i);
            if (a.getEmbeddingVector() == null || !a.isActive()) continue;

            Memory similar = MemoryService.INSTANCE.getStore().findSimilar(
                userId, scope, a.getType(), a.getEmbeddingVector());
            if (similar != null && !similar.getId().equals(a.getId())) {
                double sim = cosineSimilarity(a.getEmbeddingVector(), similar.getEmbeddingVector());
                if (sim > threshold) {
                    // 归档较旧的
                    Memory older = a.getUpdatedAt().isBefore(similar.getUpdatedAt()) ? a : similar;
                    MemoryService.INSTANCE.getStore().archiveById(older.getId());
                    older.setStatus("ARCHIVED"); // 本地标记，避免重复处理
                    deduped++;
                    log.debug("Dedup: archived memory {} (sim={})", older.getId(), String.format("%.2f", sim));
                }
            }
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

    private double cosineSimilarity(float[] a, float[] b) {
        if (a == null || b == null || a.length != b.length) return 0;
        double dot = 0, normA = 0, normB = 0;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
            normA += a[i] * a[i];
            normB += b[i] * b[i];
        }
        return dot / (Math.sqrt(normA) * Math.sqrt(normB));
    }
}
