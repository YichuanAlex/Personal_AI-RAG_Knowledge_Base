package com.winning.ihs.agentrt.find.engine;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 搜索工具门面 + 管道编排 — L0 索引 → L1 分词 → L2 扩展 → L3 召回 → L4 打分 → L5 合并 → L6 重排 → L7 TopK。
 * <p>
 * 典型用法（MCP/CLI/REST/Skill 工具搜索）：
 *
 * <pre>
 * SearchEngine engine = SearchEngine.builder().mcpPreset().build();
 * engine.index(docs);
 * List&lt;SearchResult&gt; hits = engine.search("query A-stock kline", docs, 10);
 * </pre>
 *
 * <p>Bench / 细粒度用法：</p>
 * <pre>
 * SearchEngine engine = SearchEngine.builder()
 *     .tokenizer(tokenizer)
 *     .mergeStrategy(L5MergeStrategy.RRF)
 *     .build();
 * List&lt;SearchResult&gt; hits = engine.search(query, null, docs, 5, null, bm25, field, invIdx);
 * </pre>
 */
public class SearchEngine {

    // ===== L1-L7 管道配置 =====
    private final L1Tokenizer tokenizer;
    private final L2QueryExpander queryExpander;
    private final L5MergeStrategy mergeStrategy;
    private final double[] mergeWeights;
    private final L6Reranker reranker;
    private final boolean rerankEnabled;
    private final IndexRecallMode indexRecallMode;
    private final boolean indexFallbackFullScan;

    // ===== L0 索引 + 简版搜索状态 =====
    private final L4Scorer scorer;
    private volatile L3InvertedIndex invertedIndex;

    private SearchEngine(Builder builder) {
        this.tokenizer = builder.tokenizer;
        this.queryExpander = builder.queryExpander;
        this.mergeStrategy = builder.mergeStrategy;
        this.mergeWeights = builder.mergeWeights;
        this.reranker = builder.reranker;
        this.rerankEnabled = builder.rerankEnabled;
        this.indexRecallMode = builder.indexRecallMode;
        this.indexFallbackFullScan = builder.indexFallbackFullScan;
        this.scorer = builder.scorerOverride;
    }

    // ==================== L0 索引 ====================

    /** 索引文档（构建倒排索引以加速搜索）。 */
    public void index(List<SearchDocument> documents) {
        this.invertedIndex = L0IndexBuilder.build(documents, tokenizer);
    }

    // ==================== 全量 L1-L7 搜索（bench / 细粒度用） ====================

    /**
     * 执行混合搜索 — L0 建索引在 {@link #index} 完成，
     * 本方法编排 L1 分词 → L2 扩展 → L3 召回 → L4 打分 → L5 合并 → L6 重排 → L7 TopK。
     */
    public List<SearchResult> search(String query, float[] queryVector,
                                     List<SearchDocument> documents, int topK,
                                     L3VectorIndex vectorIndex,
                                     L4Bm25Scorer bm25Scorer,
                                     L4Scorer fieldScorer,
                                     L3InvertedIndex invertedIndex) {
        if (documents == null || documents.isEmpty()) return List.of();
        if (query == null || query.isBlank()) return List.of();

        List<String> baseTokens = l1Tokenize(query);
        List<String> tokens = l2ExpandQuery(query, baseTokens);

        int candidateMultiplier = 3;
        int candidateLimit = topK > 0 ? topK * candidateMultiplier : documents.size();

        List<List<SearchResult>> recallLanes = new ArrayList<>();

        if (queryVector != null && vectorIndex != null) {
            List<SearchResult> vectorHits = l3l4VectorSearch(queryVector, vectorIndex, candidateLimit);
            if (!vectorHits.isEmpty()) recallLanes.add(vectorHits);
        }

        if (bm25Scorer != null) {
            List<SearchResult> bm25Hits = l3l4Bm25Search(query, tokens, bm25Scorer, candidateLimit);
            if (!bm25Hits.isEmpty()) recallLanes.add(bm25Hits);
        }

        if (fieldScorer != null) {
            List<SearchResult> fieldHits = l3l4FieldSearch(
                    documents, query, tokens, fieldScorer, invertedIndex, candidateLimit);
            if (!fieldHits.isEmpty()) recallLanes.add(fieldHits);
        }

        if (recallLanes.isEmpty()) return List.of();

        List<SearchResult> merged = l5MergeLanes(recallLanes);
        merged = l6Rerank(query, merged);
        return l7SelectTopK(merged, topK);
    }

    // ==================== 简版搜索（生产常用） ====================

    /** 搜索文档 — 内部延迟构建倒排索引，仅走字段路。 */
    public List<SearchResult> search(String query, List<SearchDocument> documents, int topK) {
        L3InvertedIndex localIndex = invertedIndex;
        if (localIndex == null && documents != null) {
            synchronized (this) {
                localIndex = invertedIndex;
                if (localIndex == null) {
                    localIndex = L0IndexBuilder.build(documents, tokenizer);
                    invertedIndex = localIndex;
                }
            }
        }
        return searchByFields(query, documents, scorer, localIndex, topK);
    }

    /** 简化搜索 — 仅使用加权字段评分 + 可选倒排索引加速。 */
    public List<SearchResult> searchByFields(String query, List<SearchDocument> documents,
                                             L4Scorer fieldScorer, L3InvertedIndex invertedIndex, int topK) {
        return search(query, null, documents, topK, null, null, fieldScorer, invertedIndex);
    }

    // ==================== L1 分词 ====================

    private List<String> l1Tokenize(String query) {
        return tokenizer != null ? tokenizer.tokenize(query) : List.of(query.toLowerCase());
    }

    // ==================== L2 查询扩展 ====================

    private List<String> l2ExpandQuery(String query, List<String> baseTokens) {
        return queryExpander != null ? queryExpander.expand(query, baseTokens) : baseTokens;
    }

    // ==================== L3+L4 多路召回打分 ====================

    private List<SearchResult> l3l4VectorSearch(float[] queryVector, L3VectorIndex vectorIndex, int limit) {
        return vectorIndex.search(queryVector, limit);
    }

    private List<SearchResult> l3l4Bm25Search(String query, List<String> tokens,
                                              L4Bm25Scorer bm25Scorer, int limit) {
        return bm25Scorer.search(query, tokens, limit);
    }

    private List<SearchResult> l3l4FieldSearch(List<SearchDocument> documents,
                                               String query, List<String> tokens,
                                               L4Scorer fieldScorer, L3InvertedIndex invertedIndex,
                                               int limit) {
        List<SearchDocument> candidates = l3RecallFieldCandidates(documents, tokens, invertedIndex);
        if (candidates.isEmpty()) return List.of();
        List<SearchResult> scored = l4ScoreFieldDocuments(candidates, query, tokens, fieldScorer);
        return l7SelectTopK(scored, limit);
    }

    // ==================== L3 倒排召回 ====================

    private List<SearchDocument> l3RecallFieldCandidates(List<SearchDocument> documents,
                                                         List<String> tokens,
                                                         L3InvertedIndex invertedIndex) {
        if (invertedIndex == null || indexRecallMode == IndexRecallMode.NONE
                || tokens == null || tokens.isEmpty()) {
            return documents;
        }
        Set<Integer> indices = l3ResolveIndexCandidates(invertedIndex, tokens);
        if (indices.isEmpty()) return indexFallbackFullScan ? documents : List.of();
        List<SearchDocument> candidates = new ArrayList<>(indices.size());
        for (int idx : indices) {
            SearchDocument doc = invertedIndex.getDocument(idx);
            if (doc != null) candidates.add(doc);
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

    // ==================== L4 字段打分 ====================

    private List<SearchResult> l4ScoreFieldDocuments(List<SearchDocument> candidates,
                                                     String query, List<String> tokens,
                                                     L4Scorer fieldScorer) {
        List<SearchResult> results = new ArrayList<>();
        for (SearchDocument doc : candidates) {
            double score = fieldScorer.score(doc, query, tokens);
            if (score > 0) results.add(new SearchResult(doc, score));
        }
        results.sort(Comparator.naturalOrder());
        return results;
    }

    // ==================== L5 多路合并 ====================

    private List<SearchResult> l5MergeLanes(List<List<SearchResult>> recallLanes) {
        return mergeStrategy.merge(recallLanes, mergeWeights);
    }

    // ==================== L6 重排 ====================

    private List<SearchResult> l6Rerank(String query, List<SearchResult> results) {
        if (!rerankEnabled || reranker == null) return results;
        return reranker.rerank(results, query);
    }

    // ==================== L7 TopK ====================

    private List<SearchResult> l7SelectTopK(List<SearchResult> results, int topK) {
        return L7TopKSelector.select(results, topK);
    }

    // ==================== 访问器 ====================

    public L1Tokenizer getTokenizer() { return tokenizer; }
    public L4Scorer getScorer() { return scorer; }

    public L4WeightedFieldScorer getL4WeightedFieldScorer() {
        return scorer instanceof L4WeightedFieldScorer w ? w : null;
    }

    public IndexRecallMode getIndexRecallMode() { return indexRecallMode; }

    public static Builder builder() { return new Builder(); }

    public static SearchEngine optimalMcp() {
        return builder().mcpPreset().build();
    }

    public static SearchDocument doc(String id, Map<String, String> fields) {
        String text = fields.values().stream()
                .filter(v -> v != null && !v.isBlank())
                .reduce((a, b) -> a + " " + b)
                .orElse("");
        return SearchDocument.of(id, text, fields);
    }

    // ==================== Builder ====================

    public static class Builder {
        private L1Tokenizer tokenizer = L1CompositeTokenizer.defaultTokenizer();
        private L2QueryExpander queryExpander = L2QueryExpander.defaults();
        private final L4WeightedFieldScorer.Builder scorerBuilder = L4WeightedFieldScorer.builder();
        private L4Scorer scorerOverride;
        private L5MergeStrategy mergeStrategy = L5MergeStrategy.WEIGHTED_DEDUP;
        private double[] mergeWeights = {0.7, 0.3};
        private L6Reranker reranker;
        private boolean rerankEnabled = false;
        private IndexRecallMode indexRecallMode = IndexRecallMode.UNION;
        private boolean indexFallbackFullScan = true;

        public Builder tokenizer(L1Tokenizer v) { this.tokenizer = v; return this; }
        public Builder queryExpander(L2QueryExpander v) { this.queryExpander = v; return this; }
        public Builder noQueryExpansion() { this.queryExpander = null; return this; }
        public Builder field(String name, java.util.function.Function<SearchDocument, String> extractor, double weight) {
            scorerBuilder.field(name, extractor, weight); return this;
        }
        public Builder mapField(String fieldName, double weight) {
            scorerBuilder.mapField(fieldName, weight); return this;
        }
        public Builder phraseBonus(double bonus) { scorerBuilder.phraseBonus(bonus); return this; }
        public Builder scorer(L4Scorer v) { this.scorerOverride = v; return this; }
        public Builder mergeStrategy(L5MergeStrategy v) { this.mergeStrategy = v; return this; }
        public Builder mergeWeights(double... v) { this.mergeWeights = v; return this; }
        public Builder reranker(L6Reranker v) { this.reranker = v; return this; }
        public Builder rerankEnabled(boolean v) { this.rerankEnabled = v; return this; }
        public Builder indexRecallMode(IndexRecallMode v) {
            this.indexRecallMode = v != null ? v : IndexRecallMode.UNION; return this;
        }
        public Builder indexFallbackFullScan(boolean v) { this.indexFallbackFullScan = v; return this; }

        /** 生产最优管道 P-OPT：Jieba + Expand + Union + fallback + 默认分词器 */
        public Builder optimalPipeline() { return this; }

        public Builder mcpPreset() {
            queryExpander(L2QueryExpander.forMcp());
            scorerBuilder.mapField("name", 3.0).mapField("description", 2.0)
                    .mapField("schema", 1.0).phraseBonus(5.0);
            return this;
        }
        public Builder cliPreset() {
            queryExpander(L2QueryExpander.forTool());
            scorerBuilder.mapField("name", 3.0).mapField("description", 2.0).mapField("schema", 1.0);
            return this;
        }
        public Builder restPreset() {
            queryExpander(L2QueryExpander.forRest());
            scorerBuilder.mapField("operationId", 3.0).mapField("description", 2.0)
                    .mapField("path", 1.5).mapField("tag", 1.0);
            return this;
        }
        public Builder skillPreset() {
            queryExpander(L2QueryExpander.forSkill());
            scorerBuilder.mapField("name", 3.0).mapField("tags", 2.5).mapField("description", 1.5);
            return this;
        }

        public SearchEngine build() {
            if (scorerOverride == null) scorerOverride = scorerBuilder.build();
            return new SearchEngine(this);
        }
    }
}