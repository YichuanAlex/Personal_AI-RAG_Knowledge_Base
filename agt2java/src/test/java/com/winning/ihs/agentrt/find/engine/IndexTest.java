package com.winning.ihs.agentrt.find.engine;

import com.winning.ihs.agentrt.find.engine.SearchDocument;
import com.winning.ihs.agentrt.find.engine.SearchResult;
import com.winning.ihs.agentrt.find.engine.L0IndexBuilder;
import com.winning.ihs.agentrt.find.engine.L3InvertedIndex;
import com.winning.ihs.agentrt.find.engine.L3VectorIndex;
import com.winning.ihs.agentrt.find.engine.CosineSimilarity;
import com.winning.ihs.agentrt.find.engine.L1CompositeTokenizer;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class IndexTest {

    @Test
    void invertedIndexIntersectNarrowsCandidates() {
        L1CompositeTokenizer tokenizer = L1CompositeTokenizer.defaultTokenizer();
        List<SearchDocument> docs = List.of(
                SearchDocument.of("1", "query daily kline"),
                SearchDocument.of("2", "delete user account"),
                SearchDocument.of("3", "daily report generation")
        );
        L3InvertedIndex index = L0IndexBuilder.build(docs, tokenizer);

        Set<Integer> candidates = index.intersect(List.of("daily"));
        assertThat(candidates).isNotNull();
        assertThat(candidates).contains(0, 2);
        assertThat(candidates).doesNotContain(1);
    }

    @Test
    void invertedIndexUnionExpandsCandidates() {
        L1CompositeTokenizer tokenizer = L1CompositeTokenizer.defaultTokenizer();
        List<SearchDocument> docs = List.of(
                SearchDocument.of("1", "alpha"),
                SearchDocument.of("2", "beta")
        );
        L3InvertedIndex index = L0IndexBuilder.build(docs, tokenizer);

        Set<Integer> candidates = index.union(List.of("alpha", "beta"));
        assertThat(candidates).contains(0, 1);
    }

    @Test
    void vectorIndexReturnsMostSimilar() {
        L3VectorIndex index = new L3VectorIndex();
        List<SearchDocument> docs = List.of(
                SearchDocument.of("1", "text", java.util.Map.of(), new float[]{1.0f, 0.0f}, 0),
                SearchDocument.of("2", "text", java.util.Map.of(), new float[]{0.0f, 1.0f}, 0),
                SearchDocument.of("3", "text", java.util.Map.of(), new float[]{0.9f, 0.1f}, 0)
        );
        index.index(docs);

        float[] query = {1.0f, 0.0f};
        List<SearchResult> hits = index.search(query, 2);

        assertThat(hits).hasSize(2);
        assertThat(hits.get(0).document().getId()).isEqualTo("1");
        assertThat(hits.get(0).score()).isCloseTo(1.0, within(0.01));
    }

    @Test
    void vectorIndexSkipsDocsWithoutVector() {
        L3VectorIndex index = new L3VectorIndex();
        index.index(List.of(SearchDocument.of("1", "no vector doc")));
        assertThat(index.search(new float[]{1.0f}, 5)).isEmpty();
    }
}
