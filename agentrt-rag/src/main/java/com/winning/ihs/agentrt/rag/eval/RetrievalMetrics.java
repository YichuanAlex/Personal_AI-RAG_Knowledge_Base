package com.winning.ihs.agentrt.rag.eval;

import com.winning.ihs.agentrt.rag.spi.ScoredRecord;

import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

public final class RetrievalMetrics {

    private RetrievalMetrics() {}

    static int getRelevance(List<Qrel> qrels, String docId) {
        return qrels.stream()
            .filter(q -> q.docId().equals(docId))
            .mapToInt(Qrel::relevance)
            .max()
            .orElse(0);
    }

    static boolean hasRelevant(List<Qrel> qrels, String docId, int minRelevance) {
        return qrels.stream()
            .anyMatch(q -> q.docId().equals(docId) && q.relevance() >= minRelevance);
    }

    static double log2(int x) {
        return Math.log(x) / Math.log(2);
    }

    /**
     * Recall@{1,3,5,10}: at least one golden relevant evidence (relevance >= minRelevance) in TopK.
     * Per-query boolean, 1.0 if found, 0.0 otherwise.
     */
    public static double recallAtK(List<Qrel> qrels, List<ScoredRecord> results, int k, int minRelevance) {
        if (qrels.isEmpty()) return results.isEmpty() ? 1.0 : 0.0;
        var topK = results.stream().limit(k).toList();
        boolean found = topK.stream()
            .anyMatch(r -> hasRelevant(qrels, r.docId(), minRelevance));
        return found ? 1.0 : 0.0;
    }

    /**
     * MRR@10: reciprocal rank of the first gold evidence (relevance >= minRelevance).
     */
    public static double mrr(List<Qrel> qrels, List<ScoredRecord> results, int minRelevance) {
        if (qrels.isEmpty()) return results.isEmpty() ? 1.0 : 0.0;
        int limit = Math.min(results.size(), 10);
        for (int i = 0; i < limit; i++) {
            if (hasRelevant(qrels, results.get(i).docId(), minRelevance))
                return 1.0 / (i + 1);
        }
        return 0.0;
    }

    /**
     * nDCG@K with graded relevance (0/1/2/3).
     * Uses (2^rel - 1) / log2(i+1) formula.
     * IDCG computed from qrels sorted by relevance descending.
     */
    public static double ndcg(List<Qrel> qrels, List<ScoredRecord> results, int k) {
        // 文档级 nDCG: qrels 以 docId 为粒度, 同一文档的多个 chunk 只在其最高 rank 计一次增益,
        // 否则同文档多 chunk 各记满分会使 DCG 超过 IDCG, 令 nDCG > 1 (定义域应为 [0,1])。
        double dcg = 0;
        int rank = 0;
        java.util.Set<String> countedDocs = new java.util.HashSet<>();
        for (ScoredRecord r : results) {
            if (rank >= k) break;
            if (!countedDocs.add(r.docId())) continue; // 同文档去重, 不占位次
            int rel = getRelevance(qrels, r.docId());
            dcg += (Math.pow(2, rel) - 1) / log2(rank + 2);
            rank++;
        }

        // IDCG 同样以 docId 为粒度: 每个相关文档取其最高 relevance, 降序排列。
        var idealRels = qrels.stream()
            .collect(Collectors.groupingBy(Qrel::docId,
                Collectors.mapping(Qrel::relevance,
                    Collectors.reducing(0, Integer::max))))
            .values().stream()
            .sorted(Comparator.reverseOrder())
            .toList();
        double idcg = 0;
        for (int i = 0; i < Math.min(idealRels.size(), k); i++) {
            idcg += (Math.pow(2, idealRels.get(i)) - 1) / log2(i + 2);
        }

        return idcg > 0 ? dcg / idcg : 0.0;
    }

    /**
     * Evidence Coverage@K: M/N — M expected fragments found in TopK results.
     * For MULTI_EVIDENCE queries, this naturally prevents "hit one and done".
     */
    public static double evidenceCoverage(List<String> expectedFragments, List<ScoredRecord> results, int k) {
        if (expectedFragments.isEmpty()) return 1.0;
        var topK = results.stream().limit(k).toList();
        long match = expectedFragments.stream()
            .filter(f -> topK.stream().anyMatch(r -> r.content() != null && r.content().contains(f)))
            .count();
        return (double) match / expectedFragments.size();
    }

    /**
     * Gold Evidence Recall: recall of all DIRECT_GOLD_EVIDENCE (relevance=3) documents.
     * Does not depend on K — checks full result set.
     */
    public static double goldEvidenceRecall(List<Qrel> qrels, List<ScoredRecord> results) {
        Set<String> goldDocIds = qrels.stream()
            .filter(q -> q.relevance() == Qrel.DIRECT_GOLD_EVIDENCE)
            .map(Qrel::docId)
            .collect(Collectors.toSet());
        if (goldDocIds.isEmpty()) return 1.0;
        long found = goldDocIds.stream()
            .filter(docId -> results.stream().anyMatch(r -> r.docId().equals(docId)))
            .count();
        return (double) found / goldDocIds.size();
    }

    /**
     * Hard Negative Rejection Rate: proportion of hardNegative docs NOT in TopK.
     * 1.0 = perfect (all hard negatives rejected).
     */
    public static double hardNegativeRejectionRate(List<Qrel> qrels, List<ScoredRecord> results) {
        Set<String> hardNegDocIds = qrels.stream()
            .filter(Qrel::hardNegative)
            .map(Qrel::docId)
            .collect(Collectors.toSet());
        if (hardNegDocIds.isEmpty()) return 1.0;
        long rejected = hardNegDocIds.stream()
            .filter(docId -> results.stream().noneMatch(r -> r.docId().equals(docId)))
            .count();
        return (double) rejected / hardNegDocIds.size();
    }

    /**
     * Unanswerable Retrieval Precision: for UNANSWERABLE queries,
     * checks whether system correctly avoids returning strong evidence.
     * 1.0 = no strong evidence returned (correct), 0.0 = false positive.
     */
    public static double unanswerablePrecision(List<Qrel> qrels, List<ScoredRecord> results) {
        if (results.isEmpty()) return 1.0;
        // 对 unanswerable query(qrels 为空), 任何非空结果都是误召回
        if (qrels.isEmpty()) return 0.0;
        boolean hasStrongEvidence = results.stream()
            .anyMatch(r -> hasRelevant(qrels, r.docId(), Qrel.DIRECT_GOLD_EVIDENCE));
        return hasStrongEvidence ? 0.0 : 1.0;
    }
}