package com.winning.ihs.agentrt.find.bench.model;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 单策略在数据集上的评估指标汇总。
 */
public class EvalMetrics {

    private final String strategyName;
    private final int caseCount;
    private final double hitAt1;
    private final double mrr;
    private final double recallAtK;
    private final double ndcgAtK;
    private final double zeroRate;
    private final double precisionAtK;
    private final long searchP50Nanos;
    private final long searchP95Nanos;
    private final long indexBuildNanos;
    private final Map<String, BucketMetrics> bucketMetrics;

    public EvalMetrics(String strategyName, int caseCount,
                       double hitAt1, double mrr, double recallAtK, double ndcgAtK,
                       double zeroRate, double precisionAtK,
                       long searchP50Nanos, long searchP95Nanos, long indexBuildNanos,
                       Map<String, BucketMetrics> bucketMetrics) {
        this.strategyName = strategyName;
        this.caseCount = caseCount;
        this.hitAt1 = hitAt1;
        this.mrr = mrr;
        this.recallAtK = recallAtK;
        this.ndcgAtK = ndcgAtK;
        this.zeroRate = zeroRate;
        this.precisionAtK = precisionAtK;
        this.searchP50Nanos = searchP50Nanos;
        this.searchP95Nanos = searchP95Nanos;
        this.indexBuildNanos = indexBuildNanos;
        this.bucketMetrics = bucketMetrics != null
                ? Collections.unmodifiableMap(new LinkedHashMap<>(bucketMetrics))
                : Map.of();
    }

    /** 综合得分 — 用于策略横向对比 */
    public double findScore() {
        double latencyScore = searchP95Nanos <= 5_000_000 ? 1.0
                : searchP95Nanos >= 50_000_000 ? 0.0
                : 1.0 - (searchP95Nanos - 5_000_000) / 45_000_000.0;
        return 0.45 * mrr
                + 0.25 * hitAt1
                + 0.15 * ndcgAtK
                + 0.10 * (1.0 - zeroRate)
                + 0.05 * latencyScore;
    }

    public String strategyName() { return strategyName; }
    public int caseCount() { return caseCount; }
    public double hitAt1() { return hitAt1; }
    public double mrr() { return mrr; }
    public double recallAtK() { return recallAtK; }
    public double ndcgAtK() { return ndcgAtK; }
    public double zeroRate() { return zeroRate; }
    public double precisionAtK() { return precisionAtK; }
    public long searchP50Nanos() { return searchP50Nanos; }
    public long searchP95Nanos() { return searchP95Nanos; }
    public long indexBuildNanos() { return indexBuildNanos; }
    public Map<String, BucketMetrics> bucketMetrics() { return bucketMetrics; }

    public double searchP50Ms() { return searchP50Nanos / 1_000_000.0; }
    public double searchP95Ms() { return searchP95Nanos / 1_000_000.0; }
    public double indexBuildMs() { return indexBuildNanos / 1_000_000.0; }

    /** 分桶指标（按 tag 聚合） */
    public record BucketMetrics(String tag, int count, double hitAt1, double mrr, double recallAtK) {}
}
