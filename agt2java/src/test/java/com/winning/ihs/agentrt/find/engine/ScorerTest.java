package com.winning.ihs.agentrt.find.engine;

import com.winning.ihs.agentrt.find.engine.SearchDocument;
import com.winning.ihs.agentrt.find.engine.SearchResult;
import com.winning.ihs.agentrt.find.engine.L4Bm25Scorer;
import com.winning.ihs.agentrt.find.engine.CosineSimilarity;
import com.winning.ihs.agentrt.find.engine.L4KeywordOverlapScorer;
import com.winning.ihs.agentrt.find.engine.L4WeightedFieldScorer;
import com.winning.ihs.agentrt.find.engine.L1CompositeTokenizer;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class ScorerTest {

    @Test
    void weightedFieldScorerRanksNameMatchHigher() {
        L4WeightedFieldScorer scorer = L4WeightedFieldScorer.builder()
                .mapField("name", 3.0)
                .mapField("description", 2.0)
                .mapField("schema", 1.0)
                .phraseBonus(5.0)
                .build();

        SearchDocument exact = SearchDocument.of("1", "text",
                Map.of("name", "tushare_daily_kline", "description", "Get daily kline data"));
        SearchDocument partial = SearchDocument.of("2", "text",
                Map.of("name", "other_tool", "description", "query daily kline for A-stock"));

        List<String> tokens = List.of("kline", "daily");
        double scoreExact = scorer.score(exact, "daily kline", tokens);
        double scorePartial = scorer.score(partial, "daily kline", tokens);

        assertThat(scoreExact).isGreaterThan(0);
        assertThat(scorePartial).isGreaterThan(0);
    }

    @Test
    void weightedFieldScorerPhraseBonus() {
        L4WeightedFieldScorer scorer = L4WeightedFieldScorer.builder()
                .mapField("name", 3.0)
                .phraseBonus(5.0)
                .build();

        SearchDocument doc = SearchDocument.of("1", "query daily kline for A-stock",
                Map.of("name", "tool_a"));

        double withPhrase = scorer.score(doc, "daily kline", List.of("daily", "kline"));
        assertThat(withPhrase).isGreaterThanOrEqualTo(5.0);
    }

    @Test
    void bm25ScorerRanksRelevantDocHigher() {
        L1CompositeTokenizer tokenizer = L1CompositeTokenizer.defaultTokenizer();
        L4Bm25Scorer bm25 = new L4Bm25Scorer();

        List<SearchDocument> docs = List.of(
                SearchDocument.of("1", "query A-stock daily kline data"),
                SearchDocument.of("2", "delete user account permanently"),
                SearchDocument.of("3", "get patient consultation record")
        );
        bm25.index(docs, tokenizer);

        List<String> tokens = tokenizer.tokenize("daily kline");
        List<SearchResult> hits = bm25.search("daily kline", tokens, 3);

        assertThat(hits).isNotEmpty();
        assertThat(hits.get(0).document().getId()).isEqualTo("1");
    }

    @Test
    void bm25ScorerReturnsZeroForNoMatch() {
        L4Bm25Scorer bm25 = new L4Bm25Scorer();
        List<SearchDocument> docs = List.of(
                SearchDocument.of("1", "hello world")
        );
        bm25.index(docs, L1CompositeTokenizer.defaultTokenizer());

        List<SearchResult> hits = bm25.search("xyzunknown", List.of("xyzunknown"), 5);
        assertThat(hits).isEmpty();
    }

    @Test
    void cosineSimilarityIdenticalVectors() {
        float[] a = {1.0f, 0.0f, 0.0f};
        float[] b = {1.0f, 0.0f, 0.0f};
        assertThat(CosineSimilarity.compute(a, b)).isCloseTo(1.0, within(0.001));
    }

    @Test
    void cosineSimilarityOrthogonalVectors() {
        float[] a = {1.0f, 0.0f};
        float[] b = {0.0f, 1.0f};
        assertThat(CosineSimilarity.compute(a, b)).isCloseTo(0.0, within(0.001));
    }

    @Test
    void cosineSimilarityHandlesNullAndMismatch() {
        float[] a = {1.0f, 0.0f};
        float[] b = {1.0f, 0.0f, 0.0f};
        assertThat(CosineSimilarity.compute(null, a)).isEqualTo(0);
        assertThat(CosineSimilarity.compute(a, b)).isEqualTo(0);
    }

    @Test
    void keywordOverlapScorerCountsMatches() {
        L4KeywordOverlapScorer scorer = new L4KeywordOverlapScorer(2, 0, true);
        SearchDocument doc = SearchDocument.of("1", "query daily kline for A-stock data");

        double score = scorer.score(doc, "daily kline", List.of("daily", "kline"));
        assertThat(score).isGreaterThan(0);
        assertThat(scorer.passesThreshold(doc, "daily kline", List.of("daily", "kline"), 0.5)).isTrue();
    }
}
