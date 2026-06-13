package com.winning.ihs.agentrt.find.bench.runner;

import com.winning.ihs.agentrt.find.bench.model.EvalCase;
import com.winning.ihs.agentrt.find.model.SearchResult;

import java.util.List;
import java.util.Map;

/**
 * 检索评估指标计算器。
 */
public final class MetricsCalculator {

    private MetricsCalculator() {}

    public static double hitAt1(List<SearchResult> ranked, List<String> relevant) {
        if (ranked.isEmpty() || relevant.isEmpty()) return 0;
        return relevant.contains(ranked.get(0).document().getId()) ? 1.0 : 0.0;
    }

    public static double mrr(List<SearchResult> ranked, List<String> relevant) {
        if (relevant.isEmpty()) return 0;
        for (int i = 0; i < ranked.size(); i++) {
            if (relevant.contains(ranked.get(i).document().getId())) {
                return 1.0 / (i + 1);
            }
        }
        return 0;
    }

    public static double recallAtK(List<SearchResult> ranked, List<String> relevant, int k) {
        if (relevant.isEmpty()) return 0;
        int limit = Math.min(k, ranked.size());
        long hits = ranked.subList(0, limit).stream()
                .map(r -> r.document().getId())
                .filter(relevant::contains)
                .distinct()
                .count();
        return (double) hits / relevant.size();
    }

    public static double ndcgAtK(List<SearchResult> ranked, Map<String, Double> grades, int k) {
        if (grades.isEmpty()) return 0;
        int limit = Math.min(k, ranked.size());

        double dcg = 0;
        for (int i = 0; i < limit; i++) {
            double rel = grades.getOrDefault(ranked.get(i).document().getId(), 0.0);
            dcg += (Math.pow(2, rel) - 1) / (Math.log(i + 2) / Math.log(2));
        }

        List<Double> ideal = grades.values().stream()
                .sorted((a, b) -> Double.compare(b, a))
                .limit(k)
                .toList();
        double idcg = 0;
        for (int i = 0; i < ideal.size(); i++) {
            double rel = ideal.get(i);
            idcg += (Math.pow(2, rel) - 1) / (Math.log(i + 2) / Math.log(2));
        }
        return idcg == 0 ? 0 : dcg / idcg;
    }

    /** 前 K 结果中 relevant 占比（不含 partial） */
    public static double precisionAtK(List<SearchResult> ranked, List<String> relevant,
                                      List<String> negative, int k) {
        if (ranked.isEmpty()) return 0;
        int limit = Math.min(k, ranked.size());
        int relevantHits = 0;
        for (int i = 0; i < limit; i++) {
            String id = ranked.get(i).document().getId();
            if (relevant.contains(id)) relevantHits++;
        }
        return (double) relevantHits / limit;
    }

    public static boolean isZeroResult(List<SearchResult> ranked) {
        return ranked == null || ranked.isEmpty();
    }
}
