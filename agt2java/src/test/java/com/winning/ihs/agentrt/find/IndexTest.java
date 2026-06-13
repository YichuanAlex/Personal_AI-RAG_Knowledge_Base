package com.winning.ihs.agentrt.find;

import com.winning.ihs.agentrt.find.model.SearchDocument;
import com.winning.ihs.agentrt.find.model.SearchResult;
import com.winning.ihs.agentrt.find.index.InvertedIndex;
import com.winning.ihs.agentrt.find.index.VectorIndex;
import com.winning.ihs.agentrt.find.scorer.CosineSimilarity;
import com.winning.ihs.agentrt.find.token.CompositeTokenizer;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class IndexTest {

    @Test
    void invertedIndexIntersectNarrowsCandidates() {
        CompositeTokenizer tokenizer = CompositeTokenizer.defaultTokenizer();
        List<SearchDocument> docs = List.of(
                SearchDocument.of("1", "query daily kline"),
                SearchDocument.of("2", "delete user account"),
                SearchDocument.of("3", "daily report generation")
        );
        InvertedIndex index = InvertedIndex.build(docs, tokenizer);

        Set<Integer> candidates = index.intersect(List.of("daily"));
        assertThat(candidates).isNotNull();
        assertThat(candidates).contains(0, 2);
        assertThat(candidates).doesNotContain(1);
    }

    @Test
    void invertedIndexUnionExpandsCandidates() {
        CompositeTokenizer tokenizer = CompositeTokenizer.defaultTokenizer();
        List<SearchDocument> docs = List.of(
                SearchDocument.of("1", "alpha"),
                SearchDocument.of("2", "beta")
        );
        InvertedIndex index = InvertedIndex.build(docs, tokenizer);

        Set<Integer> candidates = index.union(List.of("alpha", "beta"));
        assertThat(candidates).contains(0, 1);
    }

    @Test
    void vectorIndexReturnsMostSimilar() {
        VectorIndex index = new VectorIndex();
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
        VectorIndex index = new VectorIndex();
        index.index(List.of(SearchDocument.of("1", "no vector doc")));
        assertThat(index.search(new float[]{1.0f}, 5)).isEmpty();
    }
}
