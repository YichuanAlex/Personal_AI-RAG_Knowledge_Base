package com.winning.ihs.agentrt.rag.eval;

import com.winning.ihs.agentrt.rag.api.KnowledgePassage;
import com.winning.ihs.agentrt.rag.api.RagQuery;
import com.winning.ihs.agentrt.rag.api.RetrieveMode;
import com.winning.ihs.agentrt.rag.config.RagProperties;
import com.winning.ihs.agentrt.rag.retrieve.RetrievalPipeline;
import com.winning.ihs.agentrt.rag.spi.*;

import java.util.*;
import java.util.stream.Collectors;

public class ChallengeGate {

    public record Metrics(
            double recallAt5,
            double mrrAt10,
            double ndcgAt10,
            double hardNegRejection,
            double p95LatencyMs
    ) {}

    public record GateResult(
            boolean accepted,
            Metrics candidateMetrics,
            Metrics baselineMetrics,
            double budgetMs,
            List<String> violations
    ) {}

    public record EvaluatedConfig(
            String name,
            RetrievalPipeline pipeline,
            RagProperties props
    ) {}

    public static GateResult evaluate(
            EvaluatedConfig candidate,
            EvaluatedConfig baseline,
            List<RetrievalGoldenBenchmark.GoldenQuery> positiveQueries,
            RagVectorStore vectorStore,
            double budgetMs
    ) {
        Map<String, List<KnowledgePassage>> candResults = runAll(candidate, positiveQueries);
        Map<String, List<KnowledgePassage>> baseResults = runAll(baseline, positiveQueries);

        Metrics candMetrics = computeMetrics(candResults, positiveQueries, candidate.props);
        Metrics baseMetrics = computeMetrics(baseResults, positiveQueries, baseline.props);

        List<String> violations = new ArrayList<>();

        if (candMetrics.recallAt5 < baseMetrics.recallAt5)
            violations.add("Recall@5 degraded: " + fmt(candMetrics.recallAt5) + " < baseline " + fmt(baseMetrics.recallAt5));

        if (candMetrics.mrrAt10 < baseMetrics.mrrAt10)
            violations.add("MRR@10 degraded: " + fmt(candMetrics.mrrAt10) + " < baseline " + fmt(baseMetrics.mrrAt10));

        if (candMetrics.ndcgAt10 < baseMetrics.ndcgAt10)
            violations.add("nDCG@10 degraded: " + fmt(candMetrics.ndcgAt10) + " < baseline " + fmt(baseMetrics.ndcgAt10));

        if (candMetrics.hardNegRejection < baseMetrics.hardNegRejection)
            violations.add("HardNegRejection degraded: " + fmt(candMetrics.hardNegRejection) + " < baseline " + fmt(baseMetrics.hardNegRejection));

        if (candMetrics.p95LatencyMs > budgetMs)
            violations.add("P95 latency " + fmt(candMetrics.p95LatencyMs) + "ms exceeds budget " + fmt(budgetMs) + "ms");

        boolean accepted = violations.isEmpty();
        return new GateResult(accepted, candMetrics, baseMetrics, budgetMs, violations);
    }

    private static Map<String, List<KnowledgePassage>> runAll(EvaluatedConfig cfg, List<RetrievalGoldenBenchmark.GoldenQuery> queries) {
        Map<String, List<KnowledgePassage>> results = new LinkedHashMap<>();
        for (var q : queries) {
            var rq = new RagQuery(q.query(), "", "default", null,
                    cfg.props().getTopK(), 0.0, RetrieveMode.HYBRID);
            results.put(q.id(), cfg.pipeline().execute(rq));
        }
        return results;
    }

    static Metrics computeMetrics(
            Map<String, List<KnowledgePassage>> results,
            List<RetrievalGoldenBenchmark.GoldenQuery> queries,
            RagProperties props
    ) {
        int topK = props.getTopK();
        double sumR5 = 0, sumMRR = 0, sumNdcg = 0;
        double sumHardNeg = 0;
        List<Long> latencies = new ArrayList<>();

        for (var q : queries) {
            var hits = results.getOrDefault(q.id(), List.of());
            var fragments = q.expectedFragments();

            if (fragments.isEmpty()) {
                sumR5 += 1.0;
                sumMRR += 1.0;
                sumNdcg += 1.0;
                continue;
            }

            sumR5 += recallAtK(fragments, hits, 5);
            sumMRR += mrr(fragments, hits);
            sumNdcg += ndcg(fragments, hits, Math.min(topK, 10));
        }

        int n = queries.size();
        double recall5 = n > 0 ? sumR5 / n : 0;
        double mrrVal = n > 0 ? sumMRR / n : 0;
        double ndcgVal = n > 0 ? sumNdcg / n : 0;
        double p95 = computeP95(latencies);

        double hardNeg = computeHardNegRejection(results, queries);

        return new Metrics(recall5, mrrVal, ndcgVal, hardNeg, p95);
    }

    static double recallAtK(List<String> fragments, List<KnowledgePassage> hits, int k) {
        if (fragments.isEmpty()) return 1.0;
        var topK = hits.stream().limit(k).toList();
        long match = fragments.stream()
                .filter(f -> topK.stream().anyMatch(p -> p.content().contains(f)))
                .count();
        return (double) match / fragments.size();
    }

    static double mrr(List<String> fragments, List<KnowledgePassage> hits) {
        if (fragments.isEmpty()) return hits.isEmpty() ? 1.0 : 0.0;
        for (int i = 0; i < hits.size(); i++) {
            String c = hits.get(i).content();
            for (String f : fragments) {
                if (c.contains(f)) return 1.0 / (i + 1);
            }
        }
        return 0.0;
    }

    static double ndcg(List<String> fragments, List<KnowledgePassage> hits, int k) {
        if (fragments.isEmpty()) return 1.0;
        var topK = hits.stream().limit(k).toList();
        double dcg = 0, idcg = 0;
        int relevantCount = (int) fragments.stream()
                .filter(f -> topK.stream().anyMatch(p -> p.content().contains(f)))
                .count();

        for (int i = 0; i < topK.size(); i++) {
            var p = topK.get(i);
            boolean rel = fragments.stream().anyMatch(f -> p.content().contains(f));
            double gain = rel ? 1.0 : 0.0;
            dcg += gain / log2(i + 2);
        }
        for (int i = 0; i < Math.min(relevantCount, k); i++) {
            idcg += 1.0 / log2(i + 2);
        }
        return idcg > 0 ? dcg / idcg : 0;
    }

    private static double log2(double x) {
        return Math.log(x) / Math.log(2);
    }

    static double computeHardNegRejection(
            Map<String, List<KnowledgePassage>> results,
            List<RetrievalGoldenBenchmark.GoldenQuery> queries
    ) {
        var negs = queries.stream().filter(q -> "cat3".equals(q.category())).toList();
        if (negs.isEmpty()) return 1.0;
        long rejected = negs.stream()
                .filter(q -> {
                    var hits = results.getOrDefault(q.id(), List.of());
                    return hits.isEmpty() || hits.stream().mapToDouble(KnowledgePassage::score).max().orElse(0) < 0.3;
                })
                .count();
        return (double) rejected / negs.size();
    }

    private static double computeP95(List<Long> latencies) {
        if (latencies.isEmpty()) return 0;
        var sorted = new ArrayList<>(latencies);
        Collections.sort(sorted);
        int idx = (int) Math.ceil(0.95 * sorted.size()) - 1;
        return sorted.get(Math.max(0, idx));
    }

    private static String fmt(double d) {
        return String.format("%.4f", d);
    }
}