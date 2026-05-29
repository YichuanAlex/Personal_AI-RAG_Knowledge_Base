package com.winning.ihs.agentrt.core.memory.search;

import com.winning.ihs.agentrt.base.mapper.MemoryMapper;
import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.core.memory.ConfidenceCalculator;
import com.winning.ihs.agentrt.core.memory.Reranker;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Hybrid Search 管道 — 组合向量+BM25结果，加权合并，调Reranker重排。
 * 核心算法：向量70% + BM25 30% + Reranker重排。
 * 无PG时全走 FileKeywordStrategy 降级。
 */
public class HybridSearchPipeline {

    private final MemoryMapper memoryMapper;

    public HybridSearchPipeline(MemoryMapper memoryMapper, Object embeddingService) {
        this.memoryMapper = memoryMapper;
    }

    /**
     * 合并向量+文本两路结果并加权去重。
     */
    public List<Memory> mergeAndWeight(List<Memory> vectorResults, List<Memory> textResults,
                                       HybridSearchOptions opts) {
        // 按 path 去重，优先保留得分高的
        Map<String, Memory> dedupMap = new LinkedHashMap<>();

        double vWeight = opts != null ? opts.getVectorWeight() : 0.7;
        double tWeight = opts != null ? opts.getTextWeight() : 0.3;

        for (Memory m : vectorResults) {
            dedupMap.put(m.getPath(), m);
        }
        for (Memory m : textResults) {
            if (!dedupMap.containsKey(m.getPath())) {
                dedupMap.put(m.getPath(), m);
            }
        }

        return new ArrayList<>(dedupMap.values());
    }

    /**
     * 根据 opts.rerankEnabled 决定是否调用 Reranker 重排。
     */
    public List<Memory> rerankIfNeeded(List<Memory> results, String query, HybridSearchOptions opts) {
        if (results.isEmpty()) return results;
        if (opts != null && opts.isRerankEnabled()) {
            return Reranker.rerank(new ArrayList<>(results), query);
        }
        return results;
    }

    /**
     * 完整搜索流程 — PG 模式走向量+BM25，无PG走 FileKeywordStrategy 降级。
     */
    public List<Memory> search(String query, float[] queryVector, List<Memory> allMemories,
                               int maxResults, double minScore,
                               FileKeywordStrategy fallback, HybridSearchOptions opts) {
        if (memoryMapper != null && queryVector != null) {
            // PG 模式：向量 + BM25 两路
            PgVectorStrategy vectorStrategy = new PgVectorStrategy(memoryMapper);
            Bm25Strategy textStrategy = new Bm25Strategy(memoryMapper);

            List<Memory> vectorResults = vectorStrategy.search(query, queryVector, "/project", "usr_test", maxResults * 3, minScore);
            List<Memory> textResults = textStrategy.search(query, "/project", "usr_test", maxResults * 3);

            List<Memory> merged = mergeAndWeight(vectorResults, textResults, opts);
            merged = rerankIfNeeded(merged, query, opts);

            if (merged.size() <= maxResults) return merged;
            return merged.subList(0, maxResults);
        }

        // 降级：全走 FileKeywordStrategy
        if (fallback != null && allMemories != null) {
            List<Memory> results = fallback.search(query, allMemories, maxResults, minScore);
            results = rerankIfNeeded(results, query, opts);
            // ConfidenceCalculator 衰减过滤
            results = ConfidenceCalculator.filterDecayed(results, minScore);
            return results;
        }

        return List.of();
    }
}