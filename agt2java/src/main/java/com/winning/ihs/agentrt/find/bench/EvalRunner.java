package com.winning.ihs.agentrt.find.bench;

import com.winning.ihs.agentrt.find.bench.EvalCase;
import com.winning.ihs.agentrt.find.bench.EvalDataset;
import com.winning.ihs.agentrt.find.bench.EvalMetrics;
import com.winning.ihs.agentrt.find.bench.EvalReport;
import com.winning.ihs.agentrt.find.engine.SearchResult;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 评估执行器 — 对数据集跑策略并计算指标。
 */
public class EvalRunner {

    private final int latencyWarmupRuns;
    private final int latencyMeasureRuns;

    public EvalRunner() {
        this(3, 20);
    }

    public EvalRunner(int latencyWarmupRuns, int latencyMeasureRuns) {
        this.latencyWarmupRuns = latencyWarmupRuns;
        this.latencyMeasureRuns = latencyMeasureRuns;
    }

    /** 对单策略评估 */
    public EvalMetrics evaluate(SearchStrategy strategy, EvalDataset dataset) {
        long indexStart = System.nanoTime();
        strategy.prepare();
        long indexBuildNanos = System.nanoTime() - indexStart;

        int topK = dataset.topK();
        List<EvalCase> cases = dataset.cases();

        double sumHit1 = 0, sumMrr = 0, sumRecall = 0, sumNdcg = 0, sumPrecision = 0;
        int zeroCount = 0;

        Map<String, BucketAccumulator> buckets = new HashMap<>();

        List<Long> latencies = new ArrayList<>();

        for (EvalCase evalCase : cases) {
            // warmup per case not needed; global warmup below
            long t0 = System.nanoTime();
            List<SearchResult> ranked = strategy.search(evalCase.query(), topK);
            latencies.add(System.nanoTime() - t0);

            if (MetricsCalculator.isZeroResult(ranked)) zeroCount++;

            sumHit1 += MetricsCalculator.hitAt1(ranked, evalCase.relevant());
            sumMrr += MetricsCalculator.mrr(ranked, evalCase.relevant());
            sumRecall += MetricsCalculator.recallAtK(ranked, evalCase.relevant(), topK);
            sumNdcg += MetricsCalculator.ndcgAtK(ranked, evalCase.relevanceGrades(), topK);
            sumPrecision += MetricsCalculator.precisionAtK(ranked, evalCase.relevant(),
                    evalCase.negative(), topK);

            accumulateBuckets(buckets, evalCase, ranked, topK);
        }

        // 额外 latency 压测 — 轮询 case query，避免单 query 缓存偏差
        if (!cases.isEmpty()) {
            for (int i = 0; i < latencyWarmupRuns; i++) {
                EvalCase c = cases.get(i % cases.size());
                strategy.search(c.query(), topK);
            }
            latencies.clear();
            for (int i = 0; i < latencyMeasureRuns; i++) {
                EvalCase c = cases.get(i % cases.size());
                long t0 = System.nanoTime();
                strategy.search(c.query(), topK);
                latencies.add(System.nanoTime() - t0);
            }
        }

        latencies.sort(Long::compareTo);
        long p50 = percentile(latencies, 50);
        long p95 = percentile(latencies, 95);

        int n = Math.max(cases.size(), 1);
        Map<String, EvalMetrics.BucketMetrics> bucketMetrics = new LinkedHashMap<>();
        for (var e : buckets.entrySet()) {
            BucketAccumulator acc = e.getValue();
            bucketMetrics.put(e.getKey(), acc.toMetrics());
        }

        return new EvalMetrics(
                strategy.name(), cases.size(),
                sumHit1 / n, sumMrr / n, sumRecall / n, sumNdcg / n,
                (double) zeroCount / n, sumPrecision / n,
                p50, p95, indexBuildNanos,
                bucketMetrics
        );
    }

    /** 多策略对比评估 */
    public EvalReport compare(List<SearchStrategy> strategies, EvalDataset dataset) {
        List<EvalMetrics> results = new ArrayList<>();
        for (SearchStrategy s : strategies) {
            results.add(evaluate(s, dataset));
        }
        return new EvalReport(dataset, results);
    }

    private static void accumulateBuckets(Map<String, BucketAccumulator> buckets,
                                          EvalCase evalCase, List<SearchResult> ranked, int topK) {
        for (String tag : evalCase.tags()) {
            buckets.computeIfAbsent(tag, BucketAccumulator::new)
                    .add(evalCase, ranked, topK);
        }
        buckets.computeIfAbsent("_all", BucketAccumulator::new)
                .add(evalCase, ranked, topK);
    }

    private static long percentile(List<Long> sorted, int pct) {
        if (sorted.isEmpty()) return 0;
        int idx = (int) Math.ceil(pct / 100.0 * sorted.size()) - 1;
        return sorted.get(Math.max(0, Math.min(idx, sorted.size() - 1)));
    }

    private static class BucketAccumulator {
        private final String tag;
        private int count;
        private double hit1, mrr, recall;

        BucketAccumulator(String tag) { this.tag = tag; }

        void add(EvalCase c, List<SearchResult> ranked, int topK) {
            count++;
            hit1 += MetricsCalculator.hitAt1(ranked, c.relevant());
            mrr += MetricsCalculator.mrr(ranked, c.relevant());
            recall += MetricsCalculator.recallAtK(ranked, c.relevant(), topK);
        }

        EvalMetrics.BucketMetrics toMetrics() {
            int n = Math.max(count, 1);
            return new EvalMetrics.BucketMetrics(tag, count, hit1 / n, mrr / n, recall / n);
        }
    }
}
