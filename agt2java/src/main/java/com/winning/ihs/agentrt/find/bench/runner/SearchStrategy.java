package com.winning.ihs.agentrt.find.bench.runner;

import com.winning.ihs.agentrt.find.bench.model.EvalCase;
import com.winning.ihs.agentrt.find.model.SearchResult;

import java.util.List;
import java.util.Map;

/**
 * 检索策略统一接口 — 用于 Benchmark 横向对比。
 */
public interface SearchStrategy {

    /** 策略标识（如 A1-Field, A3-BM25, A4-Hybrid） */
    String name();

    /** 建索引 / 预热（在 evaluate 前调用一次） */
    void prepare();

    /** 执行检索 */
    List<SearchResult> search(String query, int topK);

    /**
     * 与基准策略的结果 id 集合一致率（用于验证倒排加速不丢召回）。
     * 默认不实现。
     */
    default double recallEquivalence(SearchStrategy baseline, List<String> queries, int topK) {
        if (baseline == null || queries == null || queries.isEmpty()) {
            return 1.0;
        }
        int match = 0;
        for (String q : queries) {
            List<String> a = search(q, topK).stream().map(r -> r.document().getId()).toList();
            List<String> b = baseline.search(q, topK).stream().map(r -> r.document().getId()).toList();
            if (a.equals(b)) {
                match++;
            }
        }
        return (double) match / queries.size();
    }
}
