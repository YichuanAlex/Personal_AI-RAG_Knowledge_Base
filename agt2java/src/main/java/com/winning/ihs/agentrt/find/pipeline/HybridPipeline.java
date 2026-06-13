package com.winning.ihs.agentrt.find.pipeline;

import com.winning.ihs.agentrt.find.expand.QueryExpander;
import com.winning.ihs.agentrt.find.model.SearchDocument;
import com.winning.ihs.agentrt.find.model.SearchResult;
import com.winning.ihs.agentrt.find.index.InvertedIndex;
import com.winning.ihs.agentrt.find.index.VectorIndex;
import com.winning.ihs.agentrt.find.rerank.Reranker;
import com.winning.ihs.agentrt.find.scorer.Bm25Scorer;
import com.winning.ihs.agentrt.find.scorer.Scorer;
import com.winning.ihs.agentrt.find.token.Tokenizer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * 混合搜索管道 — 泛化自 memory/HybridSearchPipeline。
 * <p>
 * 支持多路召回（向量 / BM25 / 加权字段评分）+ 合并 + 可选重排。
 */
public class HybridPipeline {

    private final Tokenizer tokenizer;
    private final QueryExpander queryExpander;
    private final MergeStrategy mergeStrategy;
    private final double[] mergeWeights;
    private final Reranker reranker;
    private final boolean rerankEnabled;
    private final IndexRecallMode indexRecallMode;
    private final boolean indexFallbackFullScan;

    private HybridPipeline(Builder builder) {
        this.tokenizer = builder.tokenizer;
        this.queryExpander = builder.queryExpander;
        this.mergeStrategy = builder.mergeStrategy;
        this.mergeWeights = builder.mergeWeights;
        this.reranker = builder.reranker;
        this.rerankEnabled = builder.rerankEnabled;
        this.indexRecallMode = builder.indexRecallMode;
        this.indexFallbackFullScan = builder.indexFallbackFullScan;
    }

    /**
     * 执行混合搜索。
     *
     * @param query        查询文本
     * @param queryVector  查询向量（可为 null，跳过向量路）
     * @param documents    文档集合
     * @param topK         返回数量上限
     * @param vectorIndex  向量索引（可为 null）
     * @param bm25Scorer   BM25 评分器（可为 null，需先 index）
     * @param fieldScorer  加权字段评分器（可为 null）
     * @param invertedIndex 倒排索引（可为 null，用于加速字段评分）
     */
    public List<SearchResult> search(String query, float[] queryVector,
                                     List<SearchDocument> documents, int topK,
                                     VectorIndex vectorIndex,
                                     Bm25Scorer bm25Scorer,
                                     Scorer fieldScorer,
                                     InvertedIndex invertedIndex) {
        if (documents == null || documents.isEmpty()) return List.of();
        if (query == null || query.isBlank()) return List.of();

        List<String> baseTokens = tokenizer != null ? tokenizer.tokenize(query) : List.of(query.toLowerCase());
        List<String> tokens = queryExpander != null
                ? queryExpander.expand(query, baseTokens)
                : baseTokens;
        int candidateMultiplier = 3;
        int candidateLimit = topK > 0 ? topK * candidateMultiplier : documents.size();

        List<List<SearchResult>> recallLanes = new ArrayList<>();

        // 向量路
        if (queryVector != null && vectorIndex != null) {
            List<SearchResult> vectorHits = vectorIndex.search(queryVector, candidateLimit);
            if (!vectorHits.isEmpty()) recallLanes.add(vectorHits);
        }

        // BM25 路
        if (bm25Scorer != null) {
            List<SearchResult> bm25Hits = bm25Scorer.search(query, tokens, candidateLimit);
            if (!bm25Hits.isEmpty()) recallLanes.add(bm25Hits);
        }

        // 加权字段评分路
        if (fieldScorer != null) {
            List<SearchResult> fieldHits = scoreWithFieldScorer(
                    documents, query, tokens, fieldScorer, invertedIndex, candidateLimit);
            if (!fieldHits.isEmpty()) recallLanes.add(fieldHits);
        }

        if (recallLanes.isEmpty()) return List.of();

        List<SearchResult> merged = mergeStrategy.merge(recallLanes, mergeWeights);

        if (rerankEnabled && reranker != null) {
            merged = reranker.rerank(merged, query);
        }

        if (topK > 0 && merged.size() > topK) {
            return merged.subList(0, topK);
        }
        return merged;
    }

    /**
     * 简化搜索 — 仅使用加权字段评分 + 可选倒排索引加速。
     */
    public List<SearchResult> searchByFields(String query, List<SearchDocument> documents,
                                             Scorer fieldScorer, InvertedIndex invertedIndex, int topK) {
        return search(query, null, documents, topK, null, null, fieldScorer, invertedIndex);
    }

    private List<SearchResult> scoreWithFieldScorer(List<SearchDocument> documents,
                                                    String query, List<String> tokens,
                                                    Scorer fieldScorer, InvertedIndex invertedIndex,
                                                    int limit) {
        List<SearchDocument> candidates = documents;

        if (invertedIndex != null && indexRecallMode != IndexRecallMode.NONE
                && tokens != null && !tokens.isEmpty()) {
            Set<Integer> indices = resolveIndexCandidates(invertedIndex, tokens);
            if (!indices.isEmpty()) {
                candidates = new ArrayList<>();
                for (int idx : indices) {
                    SearchDocument doc = invertedIndex.getDocument(idx);
                    if (doc != null) candidates.add(doc);
                }
            } else if (!indexFallbackFullScan) {
                return List.of();
            }
        }

        List<SearchResult> results = new ArrayList<>();
        for (SearchDocument doc : candidates) {
            double score = fieldScorer.score(doc, query, tokens);
            if (score > 0) {
                results.add(new SearchResult(doc, score));
            }
        }

        results.sort(Comparator.naturalOrder());
        if (limit > 0 && results.size() > limit) {
            return results.subList(0, limit);
        }
        return results;
    }

    private Set<Integer> resolveIndexCandidates(InvertedIndex invertedIndex, List<String> tokens) {
        return switch (indexRecallMode) {
            case UNION -> invertedIndex.union(tokens);
            case INTERSECT -> {
                Set<Integer> hit = invertedIndex.intersect(tokens);
                yield hit != null ? hit : Set.of();
            }
            case NONE -> Set.of();
        };
    }

    public IndexRecallMode getIndexRecallMode() {
        return indexRecallMode;
    }

    public static Builder builder() {
        return new Builder();
    }

    /** 生产最优管道默认 Builder：Jieba + Expand + Union + fallback */
    public static Builder optimalDefaults() {
        return builder()
                .indexRecallMode(IndexRecallMode.UNION)
                .indexFallbackFullScan(true);
    }

    public static class Builder {
        private Tokenizer tokenizer;
        private QueryExpander queryExpander = QueryExpander.defaults();
        private MergeStrategy mergeStrategy = MergeStrategy.WEIGHTED_DEDUP;
        private double[] mergeWeights = {0.7, 0.3};
        private Reranker reranker;
        private boolean rerankEnabled = false;
        private IndexRecallMode indexRecallMode = IndexRecallMode.UNION;
        private boolean indexFallbackFullScan = true;

        public Builder tokenizer(Tokenizer tokenizer) {
            this.tokenizer = tokenizer;
            return this;
        }

        public Builder queryExpander(QueryExpander queryExpander) {
            this.queryExpander = queryExpander;
            return this;
        }

        /** 禁用 query 扩展（用于 benchmark 对比基线） */
        public Builder noQueryExpansion() {
            this.queryExpander = null;
            return this;
        }

        public Builder mergeStrategy(MergeStrategy strategy) {
            this.mergeStrategy = strategy;
            return this;
        }

        public Builder mergeWeights(double... weights) {
            this.mergeWeights = weights;
            return this;
        }

        public Builder reranker(Reranker reranker) {
            this.reranker = reranker;
            return this;
        }

        public Builder rerankEnabled(boolean enabled) {
            this.rerankEnabled = enabled;
            return this;
        }

        public Builder indexRecallMode(IndexRecallMode mode) {
            this.indexRecallMode = mode != null ? mode : IndexRecallMode.UNION;
            return this;
        }

        public Builder indexFallbackFullScan(boolean fallback) {
            this.indexFallbackFullScan = fallback;
            return this;
        }

        public HybridPipeline build() {
            return new HybridPipeline(this);
        }
    }
}
