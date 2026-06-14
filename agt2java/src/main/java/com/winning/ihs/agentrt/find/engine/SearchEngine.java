package com.winning.ihs.agentrt.find.engine;

import com.winning.ihs.agentrt.find.engine.L0IndexBuilder;
import com.winning.ihs.agentrt.find.engine.L3InvertedIndex;
import com.winning.ihs.agentrt.find.engine.SearchPipeline;
import com.winning.ihs.agentrt.find.engine.IndexRecallMode;
import com.winning.ihs.agentrt.find.engine.L6MergeStrategy;
import com.winning.ihs.agentrt.find.engine.L4Scorer;
import com.winning.ihs.agentrt.find.engine.L4WeightedFieldScorer;
import com.winning.ihs.agentrt.find.engine.L1CompositeTokenizer;
import com.winning.ihs.agentrt.find.engine.L1Tokenizer;

import java.util.List;
import java.util.Map;

/**
 * 搜索工具门面 — 为渐进式披露场景提供开箱即用的搜索能力。
 * <p>
 * 典型用法（MCP/CLI/REST/Skill 工具搜索）：
 *
 * <pre>
 * SearchEngine engine = SearchEngine.builder()
 *     .field("name", 3.0)
 *     .field("description", 2.0)
 *     .field("schema", 1.0)
 *     .phraseBonus(5.0)
 *     .build();
 *
 * List&lt;SearchResult&gt; hits = engine.search("query A-stock kline", documents, 10);
 * </pre>
 */
public class SearchEngine {

    private final L1Tokenizer tokenizer;
    private final L4Scorer scorer;
    private final SearchPipeline pipeline;
    private volatile L3InvertedIndex invertedIndex;

    private SearchEngine(L1Tokenizer tokenizer, L4Scorer scorer, SearchPipeline pipeline) {
        this.tokenizer = tokenizer;
        this.scorer = scorer;
        this.pipeline = pipeline;
    }

    /**
     * 索引文档（构建倒排索引以加速搜索）。
     */
    public void index(List<SearchDocument> documents) {
        this.invertedIndex = L0IndexBuilder.build(documents, tokenizer);
    }

    /**
     * 搜索文档。
     */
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
        return pipeline.searchByFields(query, documents, scorer, localIndex, topK);
    }

    public L1Tokenizer getTokenizer() {
        return tokenizer;
    }

    public L4Scorer getScorer() {
        return scorer;
    }

    /** 若使用 L4WeightedFieldScorer 可直接转型 */
    public L4WeightedFieldScorer getL4WeightedFieldScorer() {
        return scorer instanceof L4WeightedFieldScorer w ? w : null;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private L1Tokenizer tokenizer = L1CompositeTokenizer.defaultTokenizer();
        private final L4WeightedFieldScorer.Builder scorerBuilder = L4WeightedFieldScorer.builder();
        private L4Scorer scorerOverride;
        private L6MergeStrategy mergeStrategy = L6MergeStrategy.WEIGHTED_DEDUP;
        private IndexRecallMode indexRecallMode;

        public Builder tokenizer(L1Tokenizer tokenizer) {
            this.tokenizer = tokenizer;
            return this;
        }

        public Builder field(String name, java.util.function.Function<SearchDocument, String> extractor, double weight) {
            scorerBuilder.field(name, extractor, weight);
            return this;
        }

        public Builder mapField(String fieldName, double weight) {
            scorerBuilder.mapField(fieldName, weight);
            return this;
        }

        public Builder phraseBonus(double bonus) {
            scorerBuilder.phraseBonus(bonus);
            return this;
        }

        /** 自定义评分器（如 L4RestSearchScorer），覆盖 preset 内置 L4WeightedFieldScorer */
        public Builder scorer(L4Scorer scorer) {
            this.scorerOverride = scorer;
            return this;
        }

        public Builder mergeStrategy(L6MergeStrategy strategy) {
            this.mergeStrategy = strategy;
            return this;
        }

        /** 生产最优管道 P-OPT：Jieba + Expand + Union + fallback + 默认分词器 */
        public Builder optimalPipeline() {
            return this;
        }

        /** 覆盖倒排召回模式（Skill 等小 corpus 场景可用 NONE 保证 tag bonus 召回） */
        public Builder indexRecallMode(IndexRecallMode mode) {
            this.indexRecallMode = mode;
            return this;
        }

        /** MCP 工具搜索预设权重 */
        public Builder mcpPreset() {
            scorerBuilder.mapField("name", 3.0)
                    .mapField("description", 2.0)
                    .mapField("schema", 1.0)
                    .phraseBonus(5.0);
            return this;
        }

        /** CLI 工具搜索预设权重 */
        public Builder cliPreset() {
            scorerBuilder.mapField("name", 3.0)
                    .mapField("description", 2.0)
                    .mapField("schema", 1.0);
            return this;
        }

        /** REST 操作搜索预设权重 */
        public Builder restPreset() {
            scorerBuilder.mapField("operationId", 3.0)
                    .mapField("description", 2.0)
                    .mapField("path", 1.5)
                    .mapField("tag", 1.0);
            return this;
        }

        /** Skill 搜索预设权重 */
        public Builder skillPreset() {
            scorerBuilder.mapField("name", 3.0)
                    .mapField("tags", 2.5)
                    .mapField("description", 1.5);
            return this;
        }

        public SearchEngine build() {
            L4Scorer scorer = scorerOverride != null ? scorerOverride : scorerBuilder.build();
            SearchPipeline.Builder pipelineBuilder = SearchPipeline.optimalDefaults()
                    .tokenizer(tokenizer)
                    .mergeStrategy(mergeStrategy)
                    .queryExpander(com.winning.ihs.agentrt.find.engine.L2QueryExpander.defaults());
            if (indexRecallMode != null) {
                pipelineBuilder.indexRecallMode(indexRecallMode);
            }
            SearchPipeline pipeline = pipelineBuilder.build();
            return new SearchEngine(tokenizer, scorer, pipeline);
        }
    }

    /** 生产最优 SearchEngine — MCP preset（P-OPT 配置） */
    public static SearchEngine optimalMcp() {
        return builder().mcpPreset().optimalPipeline().build();
    }

    /** 便捷方法：从 Map 字段构建 SearchDocument */
    public static SearchDocument doc(String id, Map<String, String> fields) {
        String text = fields.values().stream()
                .filter(v -> v != null && !v.isBlank())
                .reduce((a, b) -> a + " " + b)
                .orElse("");
        return SearchDocument.of(id, text, fields);
    }
}
