package com.winning.ihs.agentrt.core.memory;

import com.winning.ihs.agentrt.base.model.Memory;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Mirrors TS Reranker test logic 1:1.
 *
 * Tests the static rerank/filterByScore/score methods of Reranker.
 * Constructs Memory objects manually for testing.
 */
class RerankerTest {

    private Memory createMemory(String path, String content) {
        Memory m = new Memory();
        m.setPath(path);
        m.setContent(content);
        m.setDirectory("test-project");
        m.setUserId("user-001");
        return m;
    }

    @Nested
    class Rerank {

        @Test
        void returnsSameListForSingleResult() {
            Memory m = createMemory("MEMORY", "hello world");
            List<Memory> results = List.of(m);
            List<Memory> reranked = Reranker.rerank(results, "hello");
            assertThat(reranked).hasSize(1);
            assertThat(reranked.get(0).getPath()).isEqualTo("MEMORY");
        }

        @Test
        void reranksByKeywordRelevance() {
            Memory m1 = createMemory("MEMORY", "I prefer dark mode for coding");
            Memory m2 = createMemory("memory/2025-03-09", "Meeting with vendor about pricing");

            List<Memory> results = List.of(m1, m2);
            List<Memory> reranked = Reranker.rerank(results, "vendor pricing");

            // "vendor pricing" matches m2 better (contains "vendor" and "pricing")
            assertThat(reranked).hasSize(2);
            assertThat(reranked.get(0).getPath()).isEqualTo("memory/2025-03-09");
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
            Memory m1 = createMemory("MEMORY", "I prefer dark mode for coding");
            Memory m2 = createMemory("memory/2025-03-09", "Meeting with vendor about pricing");

            List<Memory> results = List.of(m1, m2);
            List<Memory> filtered = Reranker.filterByScore(results, "vendor pricing", 0.5);

            // Only m2 has sufficient keyword overlap (vendor + pricing = 2/2 = 1.0 >= 0.5)
            assertThat(filtered).hasSize(1);
            assertThat(filtered.get(0).getPath()).isEqualTo("memory/2025-03-09");
        }

        @Test
        void returnsEmptyForNoMatchingResults() {
            Memory m = createMemory("MEMORY", "hello world");
            List<Memory> results = List.of(m);
            List<Memory> filtered = Reranker.filterByScore(results, "zzzznonexistent", 0.5);
            assertThat(filtered).isEmpty();
        }

        @Test
        void returnsAllWhenAllMatch() {
            Memory m1 = createMemory("MEMORY", "vendor pricing discussed");
            Memory m2 = createMemory("memory/2025-03-09", "vendor pricing agreement");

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
            Memory m = createMemory("MEMORY", "Meeting with vendor about pricing");
            double score = Reranker.score(m, "vendor pricing");
            assertThat(score).isGreaterThan(0.5);
        }

        @Test
        void scoresLowForPartialMatch() {
            Memory m = createMemory("MEMORY", "hello world nothing here");
            double score = Reranker.score(m, "vendor pricing");
            assertThat(score).isLessThan(0.5);
        }

        @Test
        void returnsZeroForNullMemory() {
            assertThat(Reranker.score(null, "query")).isEqualTo(0);
        }

        @Test
        void returnsZeroForNullContent() {
            Memory m = createMemory("MEMORY", null);
            assertThat(Reranker.score(m, "query")).isEqualTo(0);
        }

        @Test
        void returnsZeroForNullQuery() {
            Memory m = createMemory("MEMORY", "content");
            assertThat(Reranker.score(m, null)).isEqualTo(0);
        }

        @Test
        void ignoresShortQueryWords() {
            // Words with length <= 2 are ignored in scoring
            Memory m = createMemory("MEMORY", "the big test");
            double score = Reranker.score(m, "a b test");
            // Only "test" (length > 2) counts; "a" and "b" are ignored
            assertThat(score).isEqualTo(1.0 / 3.0);
        }
    }
}