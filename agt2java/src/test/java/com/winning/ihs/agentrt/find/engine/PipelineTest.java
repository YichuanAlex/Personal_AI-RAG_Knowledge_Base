package com.winning.ihs.agentrt.find.engine;

import com.winning.ihs.agentrt.find.engine.SearchDocument;
import com.winning.ihs.agentrt.find.engine.SearchEngine;
import com.winning.ihs.agentrt.find.engine.SearchResult;
import com.winning.ihs.agentrt.find.engine.SearchPipeline;
import com.winning.ihs.agentrt.find.engine.L6MergeStrategy;
import com.winning.ihs.agentrt.find.engine.L7HeuristicReranker;
import com.winning.ihs.agentrt.find.engine.L4Bm25Scorer;
import com.winning.ihs.agentrt.find.engine.L4WeightedFieldScorer;
import com.winning.ihs.agentrt.find.engine.L1CompositeTokenizer;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class PipelineTest {

    @Test
    void mergeStrategyWeightedDedupKeepsFirstOccurrence() {
        SearchDocument doc1 = SearchDocument.of("a", "text a");
        SearchDocument doc2 = SearchDocument.of("b", "text b");

        List<SearchResult> lane1 = List.of(new SearchResult(doc1, 0.9), new SearchResult(doc2, 0.5));
        List<SearchResult> lane2 = List.of(new SearchResult(doc1, 0.7));

        List<SearchResult> merged = L6MergeStrategy.WEIGHTED_DEDUP.merge(
                List.of(lane1, lane2), new double[]{0.7, 0.3});

        assertThat(merged).hasSize(2);
        assertThat(merged.get(0).document().getId()).isEqualTo("a");
    }

    @Test
    void mergeStrategyRrfCombinesLanes() {
        SearchDocument doc1 = SearchDocument.of("a", "text");
        SearchDocument doc2 = SearchDocument.of("b", "text");

        List<SearchResult> lane1 = List.of(new SearchResult(doc1, 1.0), new SearchResult(doc2, 0.5));
        List<SearchResult> lane2 = List.of(new SearchResult(doc2, 1.0), new SearchResult(doc1, 0.5));

        List<SearchResult> merged = L6MergeStrategy.RRF.merge(
                List.of(lane1, lane2), new double[]{1.0, 1.0});

        assertThat(merged).hasSize(2);
        assertThat(merged.get(0).score()).isGreaterThan(0);
    }

    @Test
    void mergeStrategyIntersectionRequiresAllLanes() {
        SearchDocument doc1 = SearchDocument.of("a", "text");
        SearchDocument doc2 = SearchDocument.of("b", "text");

        List<SearchResult> lane1 = List.of(new SearchResult(doc1, 1.0), new SearchResult(doc2, 0.5));
        List<SearchResult> lane2 = List.of(new SearchResult(doc1, 0.8));

        List<SearchResult> merged = L6MergeStrategy.INTERSECTION.merge(
                List.of(lane1, lane2), new double[]{1.0, 1.0});

        assertThat(merged).hasSize(1);
        assertThat(merged.get(0).document().getId()).isEqualTo("a");
    }

    @Test
    void hybridPipelineSearchByFields() {
        L1CompositeTokenizer tokenizer = L1CompositeTokenizer.defaultTokenizer();
        L4WeightedFieldScorer scorer = L4WeightedFieldScorer.builder()
                .mapField("name", 3.0)
                .mapField("description", 2.0)
                .build();

        SearchPipeline pipeline = SearchPipeline.builder()
                .tokenizer(tokenizer)
                .build();

        List<SearchDocument> docs = List.of(
                SearchEngine.doc("1", Map.of("name", "tushare_daily_kline", "description", "Get daily kline")),
                SearchEngine.doc("2", Map.of("name", "delete_user", "description", "Delete user account"))
        );

        List<SearchResult> hits = pipeline.searchByFields("daily kline", docs, scorer, null, 5);
        assertThat(hits).isNotEmpty();
        assertThat(hits.get(0).document().getId()).isEqualTo("1");
    }

    @Test
    void hybridPipelineWithBm25AndRerank() {
        L1CompositeTokenizer tokenizer = L1CompositeTokenizer.defaultTokenizer();
        L4Bm25Scorer bm25 = new L4Bm25Scorer();

        List<SearchDocument> docs = List.of(
                SearchDocument.of("1", "query A-stock daily kline data"),
                SearchDocument.of("2", "delete user permanently")
        );
        bm25.index(docs, tokenizer);

        SearchPipeline pipeline = SearchPipeline.builder()
                .tokenizer(tokenizer)
                .reranker(new L7HeuristicReranker())
                .rerankEnabled(true)
                .build();

        List<SearchResult> hits = pipeline.search(
                "daily kline", null, docs, 5, null, bm25, null, null);

        assertThat(hits).isNotEmpty();
        assertThat(hits.get(0).document().getId()).isEqualTo("1");
    }

    @Test
    void searchEngineMcpPreset() {
        SearchEngine engine = SearchEngine.builder().mcpPreset().build();

        List<SearchDocument> docs = List.of(
                SearchEngine.doc("mcp:tushare/get_daily_kline",
                        Map.of("name", "get_daily_kline", "description", "Query A-stock daily kline", "schema", "ts_code trade_date")),
                SearchEngine.doc("mcp:other/delete_user",
                        Map.of("name", "delete_user", "description", "Delete user account"))
        );

        List<SearchResult> hits = engine.search("daily kline A-stock", docs, 5);
        assertThat(hits).isNotEmpty();
        assertThat(hits.get(0).document().getId()).contains("kline");
    }

    @Test
    void searchEngineRestPreset() {
        SearchEngine engine = SearchEngine.builder().restPreset().build();

        List<SearchDocument> docs = List.of(
                SearchEngine.doc("rest:p1/g1/listOrdersUsingGET",
                        Map.of("operationId", "listOrdersUsingGET", "description", "Query inpatient orders", "path", "/orders")),
                SearchEngine.doc("rest:p1/g1/deleteUserUsingDELETE",
                        Map.of("operationId", "deleteUserUsingDELETE", "description", "Delete user", "path", "/user/{id}"))
        );

        List<SearchResult> hits = engine.search("query orders", docs, 5);
        assertThat(hits).isNotEmpty();
        assertThat(hits.get(0).document().getId()).contains("listOrders");
    }
}
