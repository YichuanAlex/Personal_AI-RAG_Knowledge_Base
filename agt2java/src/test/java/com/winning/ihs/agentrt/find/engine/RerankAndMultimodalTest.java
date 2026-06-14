package com.winning.ihs.agentrt.find.engine;

import com.winning.ihs.agentrt.find.engine.SearchDocument;
import com.winning.ihs.agentrt.find.engine.SearchResult;
import com.winning.ihs.agentrt.find.engine.L6VectorCombiner;
import com.winning.ihs.agentrt.find.engine.ConfidenceDecay;
import com.winning.ihs.agentrt.find.engine.L7HeuristicReranker;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class RerankAndMultimodalTest {

    @Test
    void heuristicRerankerReordersResults() {
        SearchDocument doc1 = SearchDocument.of("1", "short kline text");
        SearchDocument doc2 = SearchDocument.of("2", "very long unrelated content ".repeat(50) + " kline");

        List<SearchResult> input = List.of(
                new SearchResult(doc2, 0.9),
                new SearchResult(doc1, 0.5)
        );

        L7HeuristicReranker reranker = new L7HeuristicReranker();
        List<SearchResult> reranked = reranker.rerank(input, "kline");

        assertThat(reranked).hasSize(2);
        // 短文本 + 关键词匹配应获得更高综合分
        assertThat(reranked.get(0).document().getId()).isEqualTo("1");
    }

    @Test
    void confidenceDecayReducesOldDocuments() {
        ConfidenceDecay decay = new ConfidenceDecay(0.1);
        long now = System.currentTimeMillis();
        long tenDaysAgo = now - 10L * 24 * 60 * 60 * 1000;

        double fresh = decay.decay(1.0, now, false);
        double old = decay.decay(1.0, tenDaysAgo, false);

        assertThat(fresh).isCloseTo(1.0, within(0.01));
        assertThat(old).isLessThan(fresh);
    }

    @Test
    void confidenceDecayDiscountSlowsDecay() {
        ConfidenceDecay decay = new ConfidenceDecay(0.1);
        long tenDaysAgo = System.currentTimeMillis() - 10L * 24 * 60 * 60 * 1000;

        double normal = decay.decay(1.0, tenDaysAgo, false);
        double discounted = decay.decay(1.0, tenDaysAgo, true);

        assertThat(discounted).isGreaterThan(normal);
    }

    @Test
    void confidenceReinforce() {
        assertThat(ConfidenceDecay.reinforce(1.0)).isCloseTo(0.8, within(0.001));
    }

    @Test
    void confidenceDecayFilterRemovesStale() {
        ConfidenceDecay decay = new ConfidenceDecay(1.0); // 高 lambda 快速衰减
        long veryOld = System.currentTimeMillis() - 365L * 24 * 60 * 60 * 1000;

        SearchDocument stale = SearchDocument.of("old", "content", java.util.Map.of(), null, veryOld);
        SearchDocument fresh = SearchDocument.of("new", "content", java.util.Map.of(), null, System.currentTimeMillis());

        List<SearchResult> results = List.of(
                new SearchResult(stale, 0.9),
                new SearchResult(fresh, 0.8)
        );

        List<SearchResult> filtered = decay.filterDecayed(results, 0.5, false);
        assertThat(filtered).extracting(r -> r.document().getId()).contains("new");
    }

    @Test
    void vectorCombinerConcatenates() {
        float[] text = {1.0f, 2.0f};
        float[] image = {3.0f, 4.0f};
        float[] combined = L6VectorCombiner.combine(text, image);

        assertThat(combined).containsExactly(1.0f, 2.0f, 3.0f, 4.0f);
    }

    @Test
    void vectorCombinerHandlesNullImage() {
        float[] text = {1.0f, 2.0f};
        float[] combined = L6VectorCombiner.combine(text, null);
        assertThat(combined).containsExactly(1.0f, 2.0f);
    }

    @Test
    void vectorCombinerEnrichContent() {
        String enriched = L6VectorCombiner.enrichContent("main text", "attachment desc", null, "  ");
        assertThat(enriched).isEqualTo("main text | attachment desc");
    }
}
