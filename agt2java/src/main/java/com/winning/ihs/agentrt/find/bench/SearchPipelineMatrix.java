package com.winning.ihs.agentrt.find.bench;

import java.util.ArrayList;
import java.util.List;

import com.winning.ihs.agentrt.find.engine.IndexRecallMode;
import com.winning.ihs.agentrt.find.engine.L0IndexBuilder;
import com.winning.ihs.agentrt.find.engine.L1CompositeTokenizer;
import com.winning.ihs.agentrt.find.engine.L1Tokenizer;
import com.winning.ihs.agentrt.find.engine.L2QueryExpander;
import com.winning.ihs.agentrt.find.engine.L3InvertedIndex;
import com.winning.ihs.agentrt.find.engine.L4Bm25Scorer;
import com.winning.ihs.agentrt.find.engine.L4Scorer;
import com.winning.ihs.agentrt.find.engine.L4WeightedFieldScorer;
import com.winning.ihs.agentrt.find.engine.L5MergeStrategy;
import com.winning.ihs.agentrt.find.engine.L6HeuristicReranker;
import com.winning.ihs.agentrt.find.engine.SearchDocument;
import com.winning.ihs.agentrt.find.engine.SearchEngine;
import com.winning.ihs.agentrt.find.engine.SearchResult;

/**
 * Search 管道评测矩阵 — P0～P9 + P-OPT。
 * <p>
 * 用于横向对比分词 / 扩展 / 召回 / 精排 / 合并各阶段组合，选出生产默认管道。
 */
public final class SearchPipelineMatrix {

    /** 生产推荐管道 ID */
    public static final String OPTIMAL_ID = "P-OPT";

    private SearchPipelineMatrix() {}

    public enum PipelineId {
        P0("P0-Legacy-FullScan"),
        P1("P1-Jieba-FullScan"),
        P2("P2-Jieba-Expand-FullScan"),
        P3("P3-Jieba-Expand-Union"),
        P4("P4-Jieba-Expand-Intersect"),
        P5("P5-Jieba-Expand-BM25"),
        P6("P6-Jieba-Expand-HybridRRF"),
        P7("P7-Jieba-Expand-HybridRerank"),
        P8("P8-Jieba-Union-NoExpand"),
        P9("P9-Legacy-Expand-Union"),
        P_OPT(OPTIMAL_ID);

        private final String label;

        PipelineId(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    /** 返回完整评测矩阵（含 P-OPT，与 P3 配置相同） */
    public static List<SearchStrategy> fullMatrix(SearchStrategies.Preset preset, List<SearchDocument> corpus) {
        List<SearchStrategy> strategies = new ArrayList<>();
        for (PipelineId id : PipelineId.values()) {
            if (id == PipelineId.P_OPT) {
                continue;
            }
            strategies.add(build(id, preset, corpus));
        }
        strategies.add(optimalStrategy(preset, corpus));
        return strategies;
    }

    /** 生产最优管道策略 — CI 门禁绑定此配置 */
    public static SearchStrategy optimalStrategy(SearchStrategies.Preset preset, List<SearchDocument> corpus) {
        return build(PipelineId.P3, preset, corpus, OPTIMAL_ID);
    }

    /** 构建 SearchEngine（生产接入用） */
    public static SearchEngine optimalEngine(SearchStrategies.Preset preset) {
        SearchEngine.Builder b = SearchEngine.builder();
        switch (preset) {
            case CLI -> b.cliPreset();
            case REST -> b.restPreset();
            case SKILL -> b.skillPreset();
            default -> b.mcpPreset();
        }
        return b.optimalPipeline().build();
    }

    public static SearchStrategy build(PipelineId id, SearchStrategies.Preset preset, List<SearchDocument> corpus) {
        return build(id, preset, corpus, id.label());
    }

    private static SearchStrategy build(PipelineId id, SearchStrategies.Preset preset,
                                        List<SearchDocument> corpus, String name) {
        L1Tokenizer tokenizer = switch (id) {
            case P0, P9 -> L1CompositeTokenizer.legacyCharTokenizer();
            default -> L1CompositeTokenizer.defaultTokenizer();
        };

        boolean expand = switch (id) {
            case P0, P1, P8 -> false;
            default -> true;
        };

        IndexRecallMode indexMode = switch (id) {
            case P0, P1, P2 -> IndexRecallMode.NONE;
            case P4 -> IndexRecallMode.INTERSECT;
            default -> IndexRecallMode.UNION;
        };

        L4WeightedFieldScorer fieldScorer = buildFieldScorer(preset);
        boolean useBm25 = id == PipelineId.P5 || id == PipelineId.P6 || id == PipelineId.P7;
        boolean useField = id != PipelineId.P5;

        SearchEngine.Builder pipeBuilder = SearchEngine.builder()
                .tokenizer(tokenizer)
                .indexRecallMode(indexMode)
                .indexFallbackFullScan(true);

        if (expand) {
            pipeBuilder.queryExpander(expanderForPreset(preset));
        } else {
            pipeBuilder.noQueryExpansion();
        }

        if (id == PipelineId.P6 || id == PipelineId.P7) {
            pipeBuilder.mergeStrategy(L5MergeStrategy.RRF).mergeWeights(0.5, 0.5);
        }
        if (id == PipelineId.P7) {
            pipeBuilder.reranker(new L6HeuristicReranker()).rerankEnabled(true);
        }

        SearchEngine pipeline = pipeBuilder.build();
        L4Bm25Scorer bm25 = useBm25 ? new L4Bm25Scorer() : null;
        Holder<L3InvertedIndex> indexHolder = indexMode == IndexRecallMode.NONE ? null : new Holder<>();

        return new SearchStrategy() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public void prepare() {
                if (bm25 != null) {
                    bm25.index(corpus, tokenizer);
                }
                if (indexHolder != null) {
                    indexHolder.value = L0IndexBuilder.build(corpus, tokenizer);
                }
            }

            @Override
            public List<SearchResult> search(String query, int topK) {
                L4Scorer field = useField ? fieldScorer : null;
                L4Bm25Scorer bm25Ref = bm25;
                L3InvertedIndex index = indexHolder != null ? indexHolder.value : null;
                return pipeline.search(query, null, corpus, topK, null, bm25Ref, field, index);
            }
        };
    }

    private static L2QueryExpander expanderForPreset(SearchStrategies.Preset preset) {
        return switch (preset) {
            case CLI -> L2QueryExpander.forTool();
            case REST -> L2QueryExpander.forRest();
            case SKILL -> L2QueryExpander.forSkill();
            default -> L2QueryExpander.forMcp();
        };
    }

    private static L4WeightedFieldScorer buildFieldScorer(SearchStrategies.Preset preset) {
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

    private static final class Holder<T> {
        T value;
    }
}
