package com.winning.ihs.agentrt.rag.eval;

import com.winning.ihs.agentrt.rag.spi.ScoredRecord;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static com.winning.ihs.agentrt.rag.eval.Qrel.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * RetrievalMetrics 纯函数测试 — fixture 驱动, 断言 graded nDCG/Recall/Coverage 计算正确。
 * 尤其验证 graded 权重与 MULTI_EVIDENCE 多证据场景。
 */
class RetrievalMetricsTest {

    static final List<Qrel> GRADED_QRELS = List.of(
        gold("docA"),     // rel=3
        relevant("docB"), // rel=2
        marginal("docC"), // rel=1
        irrelevant("docD") // rel=0
    );

    static ScoredRecord hit(String docId, double score) {
        return new ScoredRecord(docId + "-chunk", docId, "content of " + docId, score, Map.of(), "uri");
    }

    // 同一文档的不同 chunk (docId 相同, chunk id 不同), 用于验证文档级去重
    static ScoredRecord chunk(String docId, String chunkId, double score) {
        return new ScoredRecord(chunkId, docId, "content of " + chunkId, score, Map.of(), "uri");
    }

    // ═══════════════════════ Recall@K ═══════════════════════

    @Test
    @DisplayName("Recall@1: gold in top1 → 1.0")
    void recall1Hit() {
        var results = List.of(hit("docA", 0.9), hit("docB", 0.5));
        assertEquals(1.0, RetrievalMetrics.recallAtK(GRADED_QRELS, results, 1, RELEVANT));
    }

    @Test
    @DisplayName("Recall@1: gold not in top1 → 0.0")
    void recall1Miss() {
        var results = List.of(hit("docX", 0.9), hit("docA", 0.5));
        assertEquals(0.0, RetrievalMetrics.recallAtK(GRADED_QRELS, results, 1, RELEVANT));
    }

    @Test
    @DisplayName("Recall@3: all relevant in top3 → 1.0 (per-query boolean)")
    void recall3All() {
        var results = List.of(hit("docA", 0.9), hit("docB", 0.8), hit("docC", 0.7));
        assertEquals(1.0, RetrievalMetrics.recallAtK(GRADED_QRELS, results, 3, RELEVANT));
    }

    @Test
    @DisplayName("Recall@3: none relevant → 0.0")
    void recall3None() {
        var results = List.of(hit("docX", 0.9), hit("docY", 0.8), hit("docZ", 0.7));
        assertEquals(0.0, RetrievalMetrics.recallAtK(GRADED_QRELS, results, 3, RELEVANT));
    }

    @Test
    @DisplayName("Recall@K: empty qrels → empty results → 1.0")
    void recallEmptyQrels() {
        assertEquals(1.0, RetrievalMetrics.recallAtK(List.of(), List.of(), 5, RELEVANT));
    }

    @Test
    @DisplayName("Recall@K: empty qrels → non-empty results → 0.0")
    void recallEmptyQrelsNonEmptyResults() {
        assertEquals(0.0, RetrievalMetrics.recallAtK(List.of(), List.of(hit("x", 1.0)), 5, RELEVANT));
    }

    // ═══════════════════════ MRR ═══════════════════════

    @Test
    @DisplayName("MRR@10: gold at rank1 → 1.0")
    void mrrFirst() {
        var results = List.of(hit("docA", 0.9), hit("docB", 0.8));
        assertEquals(1.0, RetrievalMetrics.mrr(GRADED_QRELS, results, RELEVANT));
    }

    @Test
    @DisplayName("MRR@10: gold at rank3 → 1/3")
    void mrrThird() {
        var results = List.of(hit("docX", 0.9), hit("docY", 0.8), hit("docA", 0.7));
        assertEquals(1.0 / 3, RetrievalMetrics.mrr(GRADED_QRELS, results, RELEVANT), 1e-9);
    }

    @Test
    @DisplayName("MRR@10: no gold → 0.0")
    void mrrNone() {
        var results = List.of(hit("docX", 0.9), hit("docY", 0.8));
        assertEquals(0.0, RetrievalMetrics.mrr(GRADED_QRELS, results, RELEVANT));
    }

    // ═══════════════════════ nDCG@10 (graded) ═══════════════════════

    @Test
    @DisplayName("nDCG@10: perfect ranking → 1.0")
    void ndcgPerfect() {
        var results = List.of(hit("docA", 0.9), hit("docB", 0.8), hit("docC", 0.7), hit("docD", 0.6));
        double ndcg = RetrievalMetrics.ndcg(GRADED_QRELS, results, 10);
        assertEquals(1.0, ndcg, 1e-6);
    }

    @Test
    @DisplayName("nDCG@10: reversed ranking → < 1.0")
    void ndcgReversed() {
        var results = List.of(hit("docD", 0.9), hit("docC", 0.8), hit("docB", 0.7), hit("docA", 0.6));
        double ndcg = RetrievalMetrics.ndcg(GRADED_QRELS, results, 10);
        assertTrue(ndcg < 1.0, "reversed ranking should have nDCG < 1, got " + ndcg);
        assertTrue(ndcg > 0, "nDCG should be > 0, got " + ndcg);
    }

    @Test
    @DisplayName("nDCG@10: 值域恒在 [0,1] (含同文档多 chunk 场景, 回归 nDCG>1 bug)")
    void ndcgBoundedZeroToOne() {
        // 同一 gold 文档 docA 的 3 个 chunk 全部命中 TopK: 旧实现每 chunk 各记满分 → DCG 虚高 → nDCG>1。
        var results = List.of(
            chunk("docA", "docA-c1", 0.99),
            chunk("docA", "docA-c2", 0.98),
            chunk("docA", "docA-c3", 0.97),
            hit("docB", 0.8),
            hit("docC", 0.7));
        double ndcg = RetrievalMetrics.ndcg(GRADED_QRELS, results, 10);
        assertTrue(ndcg >= 0.0 && ndcg <= 1.0, "nDCG 必须在 [0,1], got " + ndcg);
    }

    @Test
    @DisplayName("nDCG@10: 同文档多 chunk 不改变得分 (文档级去重)")
    void ndcgDedupSameDoc() {
        var single = List.of(hit("docA", 0.9), hit("docB", 0.8), hit("docC", 0.7));
        var withDupChunks = List.of(
            chunk("docA", "docA-c1", 0.9),
            chunk("docA", "docA-c2", 0.89), // 同文档重复 chunk, 应被去重且不占位次
            hit("docB", 0.8),
            hit("docC", 0.7));
        double ndcgSingle = RetrievalMetrics.ndcg(GRADED_QRELS, single, 10);
        double ndcgDup = RetrievalMetrics.ndcg(GRADED_QRELS, withDupChunks, 10);
        assertEquals(ndcgSingle, ndcgDup, 1e-9,
            "同文档多 chunk 去重后 nDCG 应与单 chunk 一致");
    }

    @Test
    @DisplayName("nDCG@10: no relevant → 0.0")
    void ndcgNone() {
        var results = List.of(hit("docX", 0.9), hit("docY", 0.8));
        double ndcg = RetrievalMetrics.ndcg(GRADED_QRELS, results, 10);
        assertEquals(0.0, ndcg, 1e-6);
    }

    @Test
    @DisplayName("nDCG@10: gold at lower rank → lower than gold at rank1")
    void ndcgGoldLowerRank() {
        var perfect = List.of(hit("docA", 0.9), hit("docB", 0.8), hit("docC", 0.7));
        var degraded = List.of(hit("docC", 0.9), hit("docB", 0.8), hit("docA", 0.7));
        double ndcgPerfect = RetrievalMetrics.ndcg(GRADED_QRELS, perfect, 10);
        double ndcgDegraded = RetrievalMetrics.ndcg(GRADED_QRELS, degraded, 10);
        assertTrue(ndcgDegraded < ndcgPerfect,
            "degraded nDCG(" + ndcgDegraded + ") should be < perfect(" + ndcgPerfect + ")");
    }

    @Test
    @DisplayName("nDCG@10: graded weighting — gold(3) at rank1 > gold(3) at rank2 (same qrels)")
    void ndcgGradedWeighting() {
        var qrels = List.of(gold("docA"), relevant("docB"));
        var goldFirst = List.of(hit("docA", 0.9), hit("docB", 0.8));
        double ndcgGoldFirst = RetrievalMetrics.ndcg(qrels, goldFirst, 10);

        var goldSecond = List.of(hit("docB", 0.9), hit("docA", 0.8));
        double ndcgGoldSecond = RetrievalMetrics.ndcg(qrels, goldSecond, 10);

        assertTrue(ndcgGoldFirst > ndcgGoldSecond,
            "gold(3) at rank1(" + ndcgGoldFirst + ") should be > gold(3) at rank2(" + ndcgGoldSecond + ")");
    }

    // ═══════════════════════ Evidence Coverage ═══════════════════════

    @Test
    @DisplayName("EvidenceCoverage@10: all fragments found → 1.0")
    void evCovAll() {
        var results = List.of(hit("docA", 0.9));
        var resultWithContent = List.of(
            new ScoredRecord("r1", "docA", "胸痛是急性心梗最典型症状", 0.9, Map.of(), "uri")
        );
        assertEquals(1.0, RetrievalMetrics.evidenceCoverage(
            List.of("胸痛", "急性心梗", "典型症状"), resultWithContent, 10), 1e-6);
    }

    @Test
    @DisplayName("EvidenceCoverage@10: half found → 0.5")
    void evCovHalf() {
        var results = List.of(
            new ScoredRecord("r1", "docA", "胸痛 is symptom", 0.9, Map.of(), "uri")
        );
        assertEquals(0.5, RetrievalMetrics.evidenceCoverage(
            List.of("胸痛", "nonexistent"), results, 10), 1e-6);
    }

    @Test
    @DisplayName("EvidenceCoverage@10: MULTI_EVIDENCE — 需 N 个 gold, TopK 命中 M 个 = M/N")
    void evCovMultiEvidence() {
        var results = List.of(
            new ScoredRecord("r1", "docA", "PCI 再通率>95%", 0.9, Map.of(), "uri"),
            new ScoredRecord("r2", "docB", "溶栓适用120分钟内", 0.8, Map.of(), "uri")
        );
        // 5 fragments, 2 found
        double cov = RetrievalMetrics.evidenceCoverage(
            List.of("PCI", "溶栓", "时间窗", "禁忌", "出血风险"), results, 10);
        assertEquals(2.0 / 5, cov, 1e-6);
    }

    // ═══════════════════════ Gold Evidence Recall ═══════════════════════

    @Test
    @DisplayName("GoldEvidenceRecall: all gold docs found → 1.0")
    void goldRecallAllFound() {
        var qrels = List.of(gold("docA"), gold("docB"), relevant("docC"));
        var results = List.of(hit("docA", 0.9), hit("docB", 0.8));
        assertEquals(1.0, RetrievalMetrics.goldEvidenceRecall(qrels, results));
    }

    @Test
    @DisplayName("GoldEvidenceRecall: half gold docs found → 0.5")
    void goldRecallHalf() {
        var qrels = List.of(gold("docA"), gold("docB"));
        var results = List.of(hit("docA", 0.9));
        assertEquals(0.5, RetrievalMetrics.goldEvidenceRecall(qrels, results));
    }

    @Test
    @DisplayName("GoldEvidenceRecall: no gold qrels → 1.0")
    void goldRecallNoGold() {
        var qrels = List.of(relevant("docA"));
        var results = List.of(hit("docA", 0.9));
        assertEquals(1.0, RetrievalMetrics.goldEvidenceRecall(qrels, results));
    }

    // ═══════════════════════ Hard Negative Rejection Rate ═══════════════════════

    @Test
    @DisplayName("HardNegativeRejectionRate: all hard negatives rejected → 1.0")
    void hardNegRejAll() {
        var qrels = List.of(hardNegative("docA"), hardNegative("docB"), gold("docC"));
        var results = List.of(hit("docC", 0.9));
        assertEquals(1.0, RetrievalMetrics.hardNegativeRejectionRate(qrels, results));
    }

    @Test
    @DisplayName("HardNegativeRejectionRate: one hard negative leaked → 0.5")
    void hardNegRejHalf() {
        var qrels = List.of(hardNegative("docA"), hardNegative("docB"));
        var results = List.of(hit("docA", 0.9));
        assertEquals(0.5, RetrievalMetrics.hardNegativeRejectionRate(qrels, results));
    }

    @Test
    @DisplayName("HardNegativeRejectionRate: no hard negatives → 1.0")
    void hardNegRejNone() {
        var qrels = List.of(gold("docA"), relevant("docB"));
        var results = List.of(hit("docA", 0.9));
        assertEquals(1.0, RetrievalMetrics.hardNegativeRejectionRate(qrels, results));
    }

    // ═══════════════════════ Unanswerable Precision ═══════════════════════

    @Test
    @DisplayName("UnanswerablePrecision: empty results → 1.0")
    void unansPrecEmpty() {
        assertEquals(1.0, RetrievalMetrics.unanswerablePrecision(List.of(), List.of()));
    }

    @Test
    @DisplayName("UnanswerablePrecision: no strong evidence → 1.0")
    void unansPrecClean() {
        var qrels = List.of(irrelevant("docA"), marginal("docB"));
        var results = List.of(hit("docB", 0.9));
        assertEquals(1.0, RetrievalMetrics.unanswerablePrecision(qrels, results));
    }

    @Test
    @DisplayName("UnanswerablePrecision: strong evidence returned → 0.0")
    void unansPrecFail() {
        var qrels = List.of(gold("docA"));
        var results = List.of(hit("docA", 0.9));
        assertEquals(0.0, RetrievalMetrics.unanswerablePrecision(qrels, results));
    }

    @Test
    @DisplayName("UnanswerablePrecision: empty qrels + non-empty results → 0.0 (unanswerable query wrong recall)")
    void unansPrecEmptyQrelsNonEmptyResults() {
        assertEquals(0.0, RetrievalMetrics.unanswerablePrecision(List.of(), List.of(hit("docA", 0.9))));
    }

    // ═══════════════════════ Integration: Qrel factory methods ═══════════════════════

    @Test
    @DisplayName("Qrel factories: gold/relevant/marginal/hardNegative/irrelevant")
    void qrelFactories() {
        assertEquals(3, Qrel.gold("a").relevance());
        assertEquals(2, Qrel.relevant("a").relevance());
        assertEquals(1, Qrel.marginal("a").relevance());
        assertEquals(0, Qrel.hardNegative("a").relevance());
        assertEquals(0, Qrel.irrelevant("a").relevance());
        assertTrue(Qrel.hardNegative("a").hardNegative());
        assertFalse(Qrel.gold("a").hardNegative());
    }

    @Test
    @DisplayName("Qrel relevance range validation: 0-3 only")
    void qrelRelevanceRange() {
        assertThrows(IllegalArgumentException.class, () -> new Qrel("a", -1, "bad", false));
        assertThrows(IllegalArgumentException.class, () -> new Qrel("a", 4, "bad", false));
    }

    // ═══════════════════════ RetrievalGoldenFixture integrity ═══════════════════════

    @Test
    @DisplayName("GoldenFixture: 43 cases total")
    void fixtureCount() {
        assertEquals(43, RetrievalGoldenFixture.ALL_CASES.size());
    }

    @Test
    @DisplayName("GoldenFixture: 35 answerable + 8 unanswerable")
    void fixtureBreakdown() {
        assertEquals(35, RetrievalGoldenFixture.answerableCases().size());
        assertEquals(8, RetrievalGoldenFixture.casesByCategory("cat3").size());
    }

    @Test
    @DisplayName("GoldenFixture: every answerable case has at least one gold qrel")
    void fixtureAnswerableHasGold() {
        for (var c : RetrievalGoldenFixture.answerableCases()) {
            boolean hasGold = c.qrels().stream().anyMatch(q -> q.relevance() == Qrel.DIRECT_GOLD_EVIDENCE);
            assertTrue(hasGold, c.queryId() + " has no gold qrel");
        }
    }

    @Test
    @DisplayName("GoldenFixture: unanswerable cases have empty qrels")
    void fixtureUnanswerableEmptyQrels() {
        for (var c : RetrievalGoldenFixture.casesByCategory("cat3")) {
            assertTrue(c.qrels().isEmpty(), c.queryId() + " should have empty qrels");
        }
    }
}