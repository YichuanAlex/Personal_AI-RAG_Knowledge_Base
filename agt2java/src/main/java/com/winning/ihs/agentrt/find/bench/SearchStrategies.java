package com.winning.ihs.agentrt.find.bench;

import com.winning.ihs.agentrt.find.engine.L0IndexBuilder;
import com.winning.ihs.agentrt.find.engine.L3InvertedIndex;
import com.winning.ihs.agentrt.find.engine.SearchDocument;
import com.winning.ihs.agentrt.find.engine.SearchEngine;
import com.winning.ihs.agentrt.find.engine.SearchResult;
import com.winning.ihs.agentrt.find.engine.SearchPipeline;
import com.winning.ihs.agentrt.find.engine.L6MergeStrategy;
import com.winning.ihs.agentrt.find.engine.L7HeuristicReranker;
import com.winning.ihs.agentrt.find.engine.L4Bm25Scorer;
import com.winning.ihs.agentrt.find.engine.L4WeightedFieldScorer;
import com.winning.ihs.agentrt.find.engine.L1CompositeTokenizer;
import com.winning.ihs.agentrt.find.engine.L1Tokenizer;

import java.util.List;

/**
 * 内置检索策略工厂 — 对应 Benchmark 矩阵 A1～A5。
 */
public final class SearchStrategies {

    private SearchStrategies() {}

    public enum Preset { MCP, CLI, REST, SKILL }

    /** A1: 加权字段 + 全量扫描（无倒排索引） */
    public static SearchStrategy fieldFullScan(Preset preset, List<SearchDocument> corpus) {
        L4WeightedFieldScorer scorer = buildFieldScorer(preset);
        SearchPipeline pipeline = SearchPipeline.builder()
                .tokenizer(L1CompositeTokenizer.defaultTokenizer())
                .build();
        return strategy("A1-FieldFullScan", corpus, () -> {}, (q, k) ->
                pipeline.searchByFields(q, corpus, scorer, null, k));
    }

    /** A2: 加权字段 + 倒排索引加速 */
    public static SearchStrategy fieldIndexed(Preset preset, List<SearchDocument> corpus) {
        SearchEngine engine = buildEngine(preset);
        return strategy("A2-FieldIndexed", corpus,
                () -> engine.index(corpus),
                (q, k) -> engine.search(q, corpus, k));
    }

    /** A3: 内存 BM25 */
    public static SearchStrategy bm25(List<SearchDocument> corpus) {
        L4Bm25Scorer bm25 = new L4Bm25Scorer();
        L1Tokenizer tokenizer = L1CompositeTokenizer.defaultTokenizer();
        return strategy("A3-BM25", corpus,
                () -> bm25.index(corpus, tokenizer),
                (q, k) -> bm25.search(q, tokenizer.tokenize(q), k));
    }

    /** A4: BM25 + 加权字段 + RRF 混合 */
    public static SearchStrategy hybridRrf(Preset preset, List<SearchDocument> corpus) {
        L4WeightedFieldScorer fieldScorer = buildFieldScorer(preset);
        L4Bm25Scorer bm25 = new L4Bm25Scorer();
        L1Tokenizer tokenizer = L1CompositeTokenizer.defaultTokenizer();
        Holder<L3InvertedIndex> indexHolder = new Holder<>();
        SearchPipeline pipeline = SearchPipeline.builder()
                .tokenizer(tokenizer)
                .mergeStrategy(L6MergeStrategy.RRF)
                .mergeWeights(0.5, 0.5)
                .build();
        return strategy("A4-HybridRRF", corpus, () -> {
            bm25.index(corpus, tokenizer);
            indexHolder.value = L0IndexBuilder.build(corpus, tokenizer);
        }, (q, k) -> pipeline.search(q, null, corpus, k, null, bm25, fieldScorer, indexHolder.value));
    }

    /** A5: A4 + 启发式重排 */
    public static SearchStrategy hybridRrfRerank(Preset preset, List<SearchDocument> corpus) {
        L4WeightedFieldScorer fieldScorer = buildFieldScorer(preset);
        L4Bm25Scorer bm25 = new L4Bm25Scorer();
        L1Tokenizer tokenizer = L1CompositeTokenizer.defaultTokenizer();
        Holder<L3InvertedIndex> indexHolder = new Holder<>();
        SearchPipeline pipeline = SearchPipeline.builder()
                .tokenizer(tokenizer)
                .mergeStrategy(L6MergeStrategy.RRF)
                .mergeWeights(0.5, 0.5)
                .reranker(new L7HeuristicReranker())
                .rerankEnabled(true)
                .build();
        return strategy("A5-HybridRerank", corpus, () -> {
            bm25.index(corpus, tokenizer);
            indexHolder.value = L0IndexBuilder.build(corpus, tokenizer);
        }, (q, k) -> pipeline.search(q, null, corpus, k, null, bm25, fieldScorer, indexHolder.value));
    }

    /** 返回某场景默认对比策略集 */
    public static List<SearchStrategy> defaultMatrix(Preset preset, List<SearchDocument> corpus) {
        return List.of(
                fieldFullScan(preset, corpus),
                fieldIndexed(preset, corpus),
                bm25(corpus),
                hybridRrf(preset, corpus),
                hybridRrfRerank(preset, corpus)
        );
    }

    private static SearchEngine buildEngine(Preset preset) {
        SearchEngine.Builder b = SearchEngine.builder();
        switch (preset) {
            case CLI -> b.cliPreset();
            case REST -> b.restPreset();
            case SKILL -> b.skillPreset();
            default -> b.mcpPreset();
        }
        return b.build();
    }

    private static L4WeightedFieldScorer buildFieldScorer(Preset preset) {
        L4WeightedFieldScorer.Builder b = L4WeightedFieldScorer.builder();
        switch (preset) {
            case CLI -> b.mapField("name", 3.0).mapField("description", 2.0).mapField("schema", 1.0);
            case REST -> b.mapField("operationId", 3.0).mapField("description", 2.0)
                    .mapField("path", 1.5).mapField("tag", 1.0);
            case SKILL -> b.mapField("name", 3.0).mapField("tags", 2.5).mapField("description", 1.5);
            default -> b.mapField("name", 3.0).mapField("description", 2.0)
                    .mapField("schema", 1.0).phraseBonus(5.0);
        }
        return b.build();
    }

    private interface PrepareAction { void run(); }
    private interface SearchAction { List<SearchResult> search(String query, int topK); }

    private static SearchStrategy strategy(String name, List<SearchDocument> corpus,
                                           PrepareAction prepare, SearchAction search) {
        return new SearchStrategy() {
            @Override
            public String name() { return name; }

            @Override
            public void prepare() { prepare.run(); }

            @Override
            public List<SearchResult> search(String query, int topK) {
                return search.search(query, topK);
            }
        };
    }

    private static final class Holder<T> {
        T value;
    }
}
