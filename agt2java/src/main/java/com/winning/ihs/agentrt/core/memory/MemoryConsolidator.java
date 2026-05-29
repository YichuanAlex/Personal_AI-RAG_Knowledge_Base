package com.winning.ihs.agentrt.core.memory;

import com.winning.ihs.agentrt.base.model.Memory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * 记忆整合器 — Phase 6-2。
 *
 * 核心算法：
 *  ① 聚类：embedding cosine > 0.8 → 归入同一cluster
 *  ② 精炼：≥5条零散→1条精华(LLM或启发式)
 *  ③ 低价值降权：cluster中conf<0.3的条目→降到0.15，由冷存储归档接管
 *  ④ 时间门控：≥24h才触发整合
 *  ⑤ 会话门控：≥5新transcript才触发
 *  ⑥ 互斥锁：同一userId不可并发整合
 *
 * 生命周期闭环：整合降权(conf→0.15) → 冷存储归档(conf<0.2+>90天) → archive 180天过期删除
 */
public class MemoryConsolidator {

    private static final Logger log = LoggerFactory.getLogger(MemoryConsolidator.class);
    public static final int MIN_CLUSTER_SIZE = 5;
    private static final double LOW_VALUE_THRESHOLD = 0.3;
    /** 降权目标值 — 低于冷存储归档阈值0.2，让归档流程自然接管 */
    private static final double DOWNGRADE_CONFIDENCE = 0.15;

    /** 互斥锁 — per userId */
    private static final Set<String> lockSet = ConcurrentHashMap.newKeySet();

    // ── 聚类 ──

    /** cosine相似度计算 */
    public static double cosineSimilarity(float[] a, float[] b) {
        if (a == null || b == null || a.length != b.length) return 0;
        double dot = 0, normA = 0, normB = 0;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
            normA += a[i] * a[i];
            normB += b[i] * b[i];
        }
        if (normA == 0 || normB == 0) return 0;
        return dot / (Math.sqrt(normA) * Math.sqrt(normB));
    }

    /** 聚类：embedding cosine > threshold → 同一cluster */
    public static List<List<Memory>> cluster(List<Memory> memories, double threshold) {
        if (memories == null || memories.isEmpty()) return List.of();

        // 有embedding的记忆走相似度聚类
        List<Memory> withEmb = memories.stream()
            .filter(m -> m.getEmbedding() != null)
            .collect(Collectors.toList());
        List<Memory> noEmb = memories.stream()
            .filter(m -> m.getEmbedding() == null)
            .collect(Collectors.toList());

        // greedy聚类：每条记忆加入第一个相似度>threshold的cluster
        List<List<Memory>> clusters = new ArrayList<>();
        for (Memory m : withEmb) {
            boolean added = false;
            for (List<Memory> cluster : clusters) {
                // 与cluster代表(第一条)比较
                double sim = cosineSimilarity(m.getEmbedding(), cluster.get(0).getEmbedding());
                if (sim >= threshold) {
                    cluster.add(m);
                    added = true;
                    break;
                }
            }
            if (!added) {
                clusters.add(new ArrayList<>(List.of(m)));
            }
        }

        // 无embedding的记忆各归独立cluster
        for (Memory m : noEmb) {
            clusters.add(new ArrayList<>(List.of(m)));
        }

        return clusters;
    }

    // ── 精炼 ──

    /** 精炼cluster：≥5条→1条精华；<5条→跳过 */
    public static ConsolidationResult refine(List<Memory> cluster, String userId, String directory) {
        if (cluster == null || cluster.size() < MIN_CLUSTER_SIZE) {
            return ConsolidationResult.skipped();
        }

        // 合并内容 + 自动推断type
        String merged = mergeContents(cluster);
        MemoryType type = inferDominantType(cluster);

        String path = "consolidated/" + UUID.randomUUID().toString().substring(0, 8);
        return ConsolidationResult.refined(merged, type, path, cluster);
    }

    /** 合并cluster内容(启发式) */
    private static String mergeContents(List<Memory> cluster) {
        StringBuilder sb = new StringBuilder();
        sb.append("[整合] ");
        for (Memory m : cluster) {
            String content = m.getContent();
            if (content != null && !content.isEmpty()) {
                sb.append(content.trim()).append(" | ");
            }
        }
        // 去末尾 " | "
        if (sb.length() > 2 && sb.toString().endsWith(" | ")) {
            sb.setLength(sb.length() - 2);
        }
        return sb.toString();
    }

    /** 推断cluster主导类型 */
    private static MemoryType inferDominantType(List<Memory> cluster) {
        Map<MemoryType, Integer> typeCount = new HashMap<>();
        for (Memory m : cluster) {
            MemoryType type = m.getType();
            if (type == null) type = MemoryType.inferFromContent(m.getContent());
            MemoryType cat = type.getCategory();
            typeCount.merge(cat, 1, Integer::sum);
        }
        return typeCount.entrySet().stream()
            .max(Map.Entry.comparingByValue())
            .map(Map.Entry::getKey)
            .orElse(MemoryType.PROJECT);
    }

    // ── 低价值降权（不直接删除，降到0.15让冷存储归档接管） ──

    /** 找出低于threshold的记忆 — 这些将被降权而非删除 */
    public static List<Memory> findDowngradeCandidates(List<Memory> memories, double threshold) {
        if (memories == null) return List.of();
        return memories.stream()
            .filter(m -> m.getConfidence() != null && m.getConfidence() < threshold)
            .collect(Collectors.toList());
    }

    /** 对低价值记忆执行降权 — confidence降到DOWNGRADE_CONFIDENCE(0.15) */
    public static List<Memory> downgrade(List<Memory> candidates) {
        if (candidates == null || candidates.isEmpty()) return List.of();
        for (Memory m : candidates) {
            double oldConf = m.getConfidence() != null ? m.getConfidence() : 1.0;
            m.setConfidence(DOWNGRADE_CONFIDENCE);
            m.setUpdatedAt(System.currentTimeMillis());
            log.info("Consolidator downgrade: path={}, conf {} → {}", m.getPath(), oldConf, DOWNGRADE_CONFIDENCE);
        }
        return candidates;
    }

    /** 保留旧方法名作为兼容别名 */
    public static List<Memory> findLowValue(List<Memory> memories, double threshold) {
        return findDowngradeCandidates(memories, threshold);
    }

    // ── 时间门控 ──

    /** 检查记忆是否足够老(minAgeHours) */
    public static boolean isOldEnough(Memory m, int minAgeHours) {
        if (m == null || m.getCreatedAt() == null) return false;
        if (minAgeHours <= 0) return true;
        long ageMs = System.currentTimeMillis() - m.getCreatedAt();
        long ageHours = ageMs / (60 * 60 * 1000L);
        return ageHours >= minAgeHours;
    }

    // ── 会话门控 ──

    /** 检查是否有足够的新transcript(≥5) */
    public static boolean hasEnoughTranscripts(int newTranscriptCount) {
        return newTranscriptCount >= MIN_CLUSTER_SIZE;
    }

    // ── 互斥锁 ──

    /** 尝试获取锁 */
    public static boolean tryAcquireLock(String userId) {
        if (userId == null) return false;
        return lockSet.add(userId);
    }

    /** 释放锁 */
    public static void releaseLock(String userId) {
        if (userId != null) {
            lockSet.remove(userId);
        }
    }

    // ── ConsolidationResult ──

    /** 整合结果 */
    public static class ConsolidationResult {
        private final boolean skipped;
        private final String refinedContent;
        private final MemoryType type;
        private final String path;
        private final List<Memory> sourceMemories;

        private ConsolidationResult(boolean skipped, String refinedContent, MemoryType type,
                                    String path, List<Memory> sourceMemories) {
            this.skipped = skipped;
            this.refinedContent = refinedContent;
            this.type = type;
            this.path = path;
            this.sourceMemories = sourceMemories;
        }

        public static ConsolidationResult skipped() {
            return new ConsolidationResult(true, null, null, null, null);
        }

        public static ConsolidationResult refined(String content, MemoryType type, String path,
                                                   List<Memory> sourceMemories) {
            return new ConsolidationResult(false, content, type, path, sourceMemories);
        }

        public boolean isSkipped() { return skipped; }
        public String getRefinedContent() { return refinedContent; }
        public MemoryType getType() { return type; }
        public String getPath() { return path; }
        public List<Memory> getSourceMemories() { return sourceMemories; }
    }
}