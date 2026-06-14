package com.winning.ihs.agentrt.find.engine;

import com.winning.ihs.agentrt.find.engine.L2QueryExpander;
import com.winning.ihs.agentrt.find.engine.SearchDocument;
import com.winning.ihs.agentrt.find.engine.SearchResult;
import com.winning.ihs.agentrt.find.engine.L3InvertedIndex;
import com.winning.ihs.agentrt.find.engine.L3VectorIndex;
import com.winning.ihs.agentrt.find.engine.L7TopKSelector;
import com.winning.ihs.agentrt.find.engine.L6Reranker;
import com.winning.ihs.agentrt.find.engine.L4Bm25Scorer;
import com.winning.ihs.agentrt.find.engine.L4Scorer;
import com.winning.ihs.agentrt.find.engine.L1Tokenizer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Search 管道编排 — L1 分词 → L2 扩展 → L3 召回 → L4 打分 → L5 合并 → L6 重排 → L7 TopK。
 * @deprecated 使用 {@link com.winning.ihs.agentrt.find.engine.SearchEngine} — 已合并 L0-L7 全管道到 SearchEngine 单类
 */
@Deprecated
public class SearchPipeline {

    private final L1Tokenizer tokenizer;
    private final L2QueryExpander queryExpander;
    private final L5MergeStrategy mergeStrategy;
    private final double[] mergeWeights;
    private final L6Reranker reranker;
    private final boolean rerankEnabled;
    private final IndexRecallMode indexRecallMode;
    private final boolean indexFallbackFullScan;

    private SearchPipeline(Builder builder) {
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
     * 执行混合搜索 — L0 建索引在 {@link com.winning.ihs.agentrt.find.engine.SearchEngine#index} 完成，
     * 本方法编排 L1 分词 → L2 扩展 → L3 召回 → L4 打分 → L5 合并 → L6 重排 → L7 TopK。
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
                                     L3VectorIndex vectorIndex,
                                     L4Bm25Scorer bm25Scorer,
                                     L4Scorer fieldScorer,
                                     L3InvertedIndex invertedIndex) {
        if (documents == null || documents.isEmpty()) return List.of();
        if (query == null || query.isBlank()) return List.of();

        // L1 分词
        List<String> baseTokens = l1Tokenize(query);
        // L2 查询扩展
        List<String> tokens = l2ExpandQuery(query, baseTokens);

        int candidateMultiplier = 3;
        int candidateLimit = topK > 0 ? topK * candidateMultiplier : documents.size();

        List<List<SearchResult>> recallLanes = new ArrayList<>();

        // L3+L4 向量路（召回与打分合一）
        if (queryVector != null && vectorIndex != null) {
            List<SearchResult> vectorHits = l3l4VectorSearch(queryVector, vectorIndex, candidateLimit);
            if (!vectorHits.isEmpty()) recallLanes.add(vectorHits);
        }

        // L3+L4 BM25 路
        if (bm25Scorer != null) {
            List<SearchResult> bm25Hits = l3l4Bm25Search(query, tokens, bm25Scorer, candidateLimit);
            if (!bm25Hits.isEmpty()) recallLanes.add(bm25Hits);
        }

        // L3 倒排召回 → L4 字段打分 → L5 候选 TopK
        if (fieldScorer != null) {
            List<SearchResult> fieldHits = l3l4FieldSearch(
                    documents, query, tokens, fieldScorer, invertedIndex, candidateLimit);
            if (!fieldHits.isEmpty()) recallLanes.add(fieldHits);
        }

        if (recallLanes.isEmpty()) return List.of();

        // L5 多路合并
        List<SearchResult> merged = l5MergeLanes(recallLanes);

        // L6 可选重排
        merged = l6Rerank(query, merged);

        // L7 最终 TopK
        return l7SelectTopK(merged, topK);
    }

    /**
     * 简化搜索 — 仅使用加权字段评分 + 可选倒排索引加速。
     */
    public List<SearchResult> searchByFields(String query, List<SearchDocument> documents,
                                             L4Scorer fieldScorer, L3InvertedIndex invertedIndex, int topK) {
        return search(query, null, documents, topK, null, null, fieldScorer, invertedIndex);
    }

    // ===== L1 分词 =====

    private List<String> l1Tokenize(String query) {
        return tokenizer != null ? tokenizer.tokenize(query) : List.of(query.toLowerCase());
    }

    // ===== L2 查询扩展 =====

    private List<String> l2ExpandQuery(String query, List<String> baseTokens) {
        return queryExpander != null ? queryExpander.expand(query, baseTokens) : baseTokens;
    }

    // ===== L3+L4 多路召回打分 =====

    private List<SearchResult> l3l4VectorSearch(float[] queryVector, L3VectorIndex vectorIndex, int limit) {
        return vectorIndex.search(queryVector, limit);
    }

    private List<SearchResult> l3l4Bm25Search(String query, List<String> tokens,
                                              L4Bm25Scorer bm25Scorer, int limit) {
        return bm25Scorer.search(query, tokens, limit);
    }

    /** L3 倒排召回 → L4 字段打分 → L7 候选 TopK。 */
    private List<SearchResult> l3l4FieldSearch(List<SearchDocument> documents,
                                               String query, List<String> tokens,
                                               L4Scorer fieldScorer, L3InvertedIndex invertedIndex,
                                               int limit) {
        List<SearchDocument> candidates = l3RecallFieldCandidates(documents, tokens, invertedIndex);
        if (candidates.isEmpty()) {
            return List.of();
        }
        List<SearchResult> scored = l4ScoreFieldDocuments(candidates, query, tokens, fieldScorer);
        return l7SelectTopK(scored, limit);
    }

    // ===== L3 倒排召回 =====

    private List<SearchDocument> l3RecallFieldCandidates(List<SearchDocument> documents,
                                                         List<String> tokens,
                                                         L3InvertedIndex invertedIndex) {
        if (invertedIndex == null || indexRecallMode == IndexRecallMode.NONE
                || tokens == null || tokens.isEmpty()) {
            return documents;
        }
        Set<Integer> indices = l3ResolveIndexCandidates(invertedIndex, tokens);
        if (indices.isEmpty()) {
            return indexFallbackFullScan ? documents : List.of();
        }
        List<SearchDocument> candidates = new ArrayList<>(indices.size());
        for (int idx : indices) {
            SearchDocument doc = invertedIndex.getDocument(idx);
            if (doc != null) {
                candidates.add(doc);
            }
        }
        return candidates;
    }

    private Set<Integer> l3ResolveIndexCandidates(L3InvertedIndex invertedIndex, List<String> tokens) {
        return switch (indexRecallMode) {
            case UNION -> invertedIndex.union(tokens);
            case INTERSECT -> {
                Set<Integer> hit = invertedIndex.intersect(tokens);
                yield hit != null ? hit : Set.of();
            }
            case NONE -> Set.of();
        };
    }

    // ===== L4 字段打分 =====

    private List<SearchResult> l4ScoreFieldDocuments(List<SearchDocument> candidates,
                                                     String query, List<String> tokens,
                                                     L4Scorer fieldScorer) {
        List<SearchResult> results = new ArrayList<>();
        for (SearchDocument doc : candidates) {
            double score = fieldScorer.score(doc, query, tokens);
            if (score > 0) {
                results.add(new SearchResult(doc, score));
            }
        }
        results.sort(Comparator.naturalOrder());
        return results;
    }

    // ===== L5 多路合并 =====

    private List<SearchResult> l5MergeLanes(List<List<SearchResult>> recallLanes) {
        return mergeStrategy.merge(recallLanes, mergeWeights);
    }

    // ===== L6 重排 =====

    private List<SearchResult> l6Rerank(String query, List<SearchResult> results) {
        if (!rerankEnabled || reranker == null) {
            return results;
        }
        return reranker.rerank(results, query);
    }

    // ===== L7 TopK =====

    private List<SearchResult> l7SelectTopK(List<SearchResult> results, int topK) {
        return L7TopKSelector.select(results, topK);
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
        private L1Tokenizer tokenizer;
        private L2QueryExpander queryExpander = L2QueryExpander.defaults();
        private L5MergeStrategy mergeStrategy = L5MergeStrategy.WEIGHTED_DEDUP;
        private double[] mergeWeights = {0.7, 0.3};
        private L6Reranker reranker;
        private boolean rerankEnabled = false;
        private IndexRecallMode indexRecallMode = IndexRecallMode.UNION;
        private boolean indexFallbackFullScan = true;

        public Builder tokenizer(L1Tokenizer tokenizer) {
            this.tokenizer = tokenizer;
            return this;
        }

        public Builder queryExpander(L2QueryExpander queryExpander) {
            this.queryExpander = queryExpander;
            return this;
        }

        /** 禁用 query 扩展（用于 benchmark 对比基线） */
        public Builder noQueryExpansion() {
            this.queryExpander = null;
            return this;
        }

        public Builder mergeStrategy(L5MergeStrategy strategy) {
            this.mergeStrategy = strategy;
            return this;
        }

        public Builder mergeWeights(double... weights) {
            this.mergeWeights = weights;
            return this;
        }

        public Builder reranker(L6Reranker reranker) {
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

        public SearchPipeline build() {
            return new SearchPipeline(this);
        }
    }
}
