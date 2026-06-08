package com.winning.ihs.agentrt.core.memory;

import com.winning.ihs.agentrt.base.model.Memory;

/**
    * 冷存储与知识演化闭环 — Phase 8-3
    * 核心逻辑：
    * ① 归档条件: conf<0.2 + >90天无引用 → archive表
    * ② 自动归档: conf<0.1 → ConfidenceCalculator检测触发
    * ③ 高频引用提升: 引用次数→conf回升(不超过1.0)
    * ④ 归档超期删除: >180天 → 从archive表删除
    * ⑤ 归档不在日常检索返回(通过ConfidenceCalculator衰减过滤)
 */
public class ColdStorage {

    private static final double AUTO_ARCHIVE_THRESHOLD = 0.1;
    private static final double PROMOTION_FACTOR = 0.05; // 每次引用提升5%
    private static final double MAX_CONFIDENCE = 1.0;

    // ── 归档条件 ──

    /** 判断记忆是否应归档: conf<=threshold AND age>=minAgeDays */
    public static boolean shouldArchive(Memory m, double confThreshold, int minAgeDays) {
        if (m == null) return false;
        double conf = m.getConfidence() != null ? m.getConfidence() : 1.0;
        if (conf > confThreshold) return false; // >threshold不归档, <=threshold归档

        long updatedAt = m.getUpdatedAt() != null ? m.getUpdatedAt() : 0;
        if (updatedAt == 0) return false;

        long ageDays = (System.currentTimeMillis() - updatedAt) / (24L * 60 * 60 * 1000);
        return ageDays >= minAgeDays;
    }

    /** 自动归档检测: conf<0.1 → 应归档 */
    public static boolean shouldAutoArchive(Memory m) {
        if (m == null) return false;
        double conf = m.getConfidence() != null ? m.getConfidence() : 1.0;
        return conf < AUTO_ARCHIVE_THRESHOLD;
    }

    // ── 高频引用提升 ──

    /** 高频引用自动提升: 每次引用+5%, 不超过1.0 */
    public static double promoteFrequentReference(Memory m, int referenceCount) {
        if (m == null || referenceCount <= 0) {
            return m != null && m.getConfidence() != null ? m.getConfidence() : 1.0;
        }
        double base = m.getConfidence() != null ? m.getConfidence() : 1.0;
        double boost = referenceCount * PROMOTION_FACTOR;
        double result = base + boost;
        return Math.min(result, MAX_CONFIDENCE);
    }

    // ── 归档超期删除 ──

    /** 判断归档记录是否应删除: archived_at > expiryDays天前 */
    public static boolean shouldDeleteExpired(long archivedAt, int expiryDays) {
        if (archivedAt <= 0) return false;
        long ageDays = (System.currentTimeMillis() - archivedAt) / (24L * 60 * 60 * 1000);
        return ageDays >= expiryDays;
    }

    // ── ArchiveRecord ──

    /** 归档记录 — 含id(PK) + 原始字段 + source + archivedAt(CHAR(19)格式字符串) */
    public static class ArchiveRecord {
        private final String id;
        private final String originalId;
        private final String originalPath;
        private final String content;
        private final Double confidence;
        private final String type;
        private final String directory;
        private final String userId;
        private final String source;
        private final String archivedAtFormatted;

        public ArchiveRecord(String id, String originalId, String originalPath, String content,
                             Double confidence, String type, String directory,
                             String userId, String source, String archivedAtFormatted) {
            this.id = id;
            this.originalId = originalId;
            this.originalPath = originalPath;
            this.content = content;
            this.confidence = confidence;
            this.type = type;
            this.directory = directory;
            this.userId = userId;
            this.source = source;
            this.archivedAtFormatted = archivedAtFormatted;
        }

        /** 从Memory对象创建归档记录 — 保留source字段以支持恢复后的lambdaDiscount */
        public static ArchiveRecord from(Memory m, long archivedAt) {
            return new ArchiveRecord(
                java.util.UUID.randomUUID().toString(),
                m != null ? m.getId() : null,
                m != null ? m.getPath() : null,
                m != null ? m.getContent() : null,
                m != null ? m.getConfidence() : null,
                m != null ? m.getTypeString() : null,
                m != null ? m.getDirectory() : null,
                m != null ? m.getUserId() : null,
                m != null ? m.getSource() : null,
                com.winning.ihs.agentrt.base.utils.AgentRtTime.format(archivedAt)
            );
        }

        public String getId() { return id; }
        public String getOriginalId() { return originalId; }
        public String getOriginalPath() { return originalPath; }
        public String getContent() { return content; }
        public Double getConfidence() { return confidence; }
        public String getType() { return type; }
        public String getDirectory() { return directory; }
        public String getUserId() { return userId; }
        public String getSource() { return source; }
        public String getArchivedAtFormatted() { return archivedAtFormatted; }
    }
}