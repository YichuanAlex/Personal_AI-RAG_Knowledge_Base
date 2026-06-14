package com.winning.ihs.agentrt.find.engine;

/**
 * 余弦相似度工具 — 计算两个向量的 cosine 相似度。
 * <p>
 * similarity = (A · B) / (|A| × |B|)
 */
public final class CosineSimilarity {

    private CosineSimilarity() {}

    /**
     * 计算两个向量的余弦相似度。
     *
     * @return 相似度 [-1, 1]，维度不匹配或零向量时返回 0
     */
    public static double compute(float[] a, float[] b) {
        if (a == null || b == null || a.length == 0 || b.length == 0 || a.length != b.length) {
            return 0;
        }

        double dot = 0, normA = 0, normB = 0;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
            normA += a[i] * a[i];
            normB += b[i] * b[i];
        }

        if (normA == 0 || normB == 0) return 0;
        return dot / (Math.sqrt(normA) * Math.sqrt(normB));
    }

    /**
     * 将 float[] 转为 pgvector 格式字符串 [0.1,0.2,...]。
     */
    public static String toVectorString(float[] vec) {
        if (vec == null || vec.length == 0) return "[]";
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < vec.length; i++) {
            if (i > 0) sb.append(",");
            sb.append(vec[i]);
        }
        sb.append("]");
        return sb.toString();
    }
}
