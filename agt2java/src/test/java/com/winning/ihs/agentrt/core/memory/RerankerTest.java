package com.winning.ihs.agentrt.core.memory;

import com.winning.ihs.agentrt.base.model.Memory;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests the static rerank/filterByScore/score methods of Reranker.
 * Updated for new Memory model (no path/directory fields).
 */
class RerankerTest {

    private Memory createMemory(String scope, String content) {
        Memory m = new Memory();
        m.setWorkspaceScope(scope);
        m.setContent(content);
        m.setUserId("user-001");
        m.setUpdatedAt(Instant.now());
        return m;
    }

    @Nested
    class Rerank {

        @Test
        void returnsSameListForSingleResult() {
            Memory m = createMemory("test", "hello world");
            List<Memory> results = List.of(m);
            List<Memory> reranked = Reranker.rerank(results, "hello");
            assertThat(reranked).hasSize(1);
            assertThat(reranked.get(0).getContent()).isEqualTo("hello world");
        }

        @Test
        void reranksByKeywordRelevance() {
            Memory m1 = createMemory("test", "I prefer dark mode for coding");
            Memory m2 = createMemory("test", "Meeting with vendor about pricing");

            List<Memory> results = List.of(m1, m2);
            List<Memory> reranked = Reranker.rerank(results, "vendor pricing");

            // "vendor pricing" matches m2 better
            assertThat(reranked).hasSize(2);
            assertThat(reranked.get(0).getContent()).isEqualTo("Meeting with vendor about pricing");
        }

        @Test
        void returnsEmptyListForEmptyInput() {
            List<Memory> results = List.of();
            List<Memory> reranked = Reranker.rerank(results, "query");
            assertThat(reranked).isEmpty();
        }
    }

    @Nested
    class FilterByScore {

        @Test
        void filtersResultsBelowMinimumScore() {
            Memory m1 = createMemory("test", "I prefer dark mode for coding");
            Memory m2 = createMemory("test", "Meeting with vendor about pricing");

            List<Memory> results = List.of(m1, m2);
            List<Memory> filtered = Reranker.filterByScore(results, "vendor pricing", 0.5);

            assertThat(filtered).hasSize(1);
            assertThat(filtered.get(0).getContent()).isEqualTo("Meeting with vendor about pricing");
        }

        @Test
        void returnsEmptyForNoMatchingResults() {
            Memory m = createMemory("test", "hello world");
            List<Memory> results = List.of(m);
            List<Memory> filtered = Reranker.filterByScore(results, "zzzznonexistent", 0.5);
            assertThat(filtered).isEmpty();
        }

        @Test
        void returnsAllWhenAllMatch() {
            Memory m1 = createMemory("test", "vendor pricing discussed");
            Memory m2 = createMemory("test", "vendor pricing agreement");

            List<Memory> results = List.of(m1, m2);
            List<Memory> filtered = Reranker.filterByScore(results, "vendor pricing", 0.5);
            assertThat(filtered).hasSize(2);
        }

        @Test
        void returnsEmptyListForEmptyInput() {
            List<Memory> results = List.of();
            List<Memory> filtered = Reranker.filterByScore(results, "query", 0.5);
            assertThat(filtered).isEmpty();
        }
    }

    @Nested
    class Score {

        @Test
        void scoresHighForFullKeywordMatch() {
            Memory m = createMemory("test", "Meeting with vendor about pricing");
            double score = Reranker.score(m, "vendor pricing");
            assertThat(score).isGreaterThan(0.5);
        }

        @Test
        void scoresLowForPartialMatch() {
            Memory m = createMemory("test", "hello world nothing here");
            double score = Reranker.score(m, "vendor pricing");
            assertThat(score).isLessThan(0.5);
        }

        @Test
        void returnsZeroForNullMemory() {
            assertThat(Reranker.score(null, "query")).isEqualTo(0);
        }

        @Test
        void returnsZeroForNullContent() {
            Memory m = createMemory("test", null);
            assertThat(Reranker.score(m, "query")).isEqualTo(0);
        }

        @Test
        void returnsZeroForNullQuery() {
            Memory m = createMemory("test", "content");
            assertThat(Reranker.score(m, null)).isEqualTo(0);
        }

        @Test
        void ignoresShortQueryWords() {
            Memory m = createMemory("test", "the big test");
            double score = Reranker.score(m, "a b test");
            assertThat(score).isEqualTo(1.0 / 3.0);
        }
    }
}
