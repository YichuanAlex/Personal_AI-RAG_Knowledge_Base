package com.winning.ihs.agentrt.core.memory;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Nested;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Mirrors TS test/memory/tokenizer.test.ts 1:1.
 *
 * NOTE: The TS Tokenizer uses jieba for Chinese segmentation, but the Java
 * Tokenizer class uses a simple CHARS_PER_TOKEN ratio for estimation.
 * The tests below reflect the *Java* API (estimateTokens, truncateToTokens,
 * exceedsBudget) which mirrors the TS Tokenizer's estimation methods rather
 * than its segmentation methods. When the Java class gains true Chinese
 * tokenization (tokenize/tokenizeQuery), these tests should be extended.
 */
class TokenizerTest {

    @Nested
    class EstimateTokens {

        @Test
        void returnsZeroForNull() {
            assertThat(Tokenizer.estimateTokens(null)).isEqualTo(0);
        }

        @Test
        void returnsZeroForEmptyString() {
            assertThat(Tokenizer.estimateTokens("")).isEqualTo(0);
        }

        @Test
        void estimatesTokenCountBasedOnLength() {
            // CHARS_PER_TOKEN = 3
            assertThat(Tokenizer.estimateTokens("abc")).isEqualTo(1);
            assertThat(Tokenizer.estimateTokens("abcdefghi")).isEqualTo(3);
            assertThat(Tokenizer.estimateTokens("a")).isEqualTo(0);
            assertThat(Tokenizer.estimateTokens("ab")).isEqualTo(0);
        }

        @Test
        void handlesChineseText() {
            // Chinese characters: each counts as 1 char, so 8 chars -> 8/3 = 2 tokens
            assertThat(Tokenizer.estimateTokens("今天和供应商讨论")).isEqualTo(2);
        }
    }

    @Nested
    class TruncateToTokens {

        @Test
        void returnsNullForNullInput() {
            assertThat(Tokenizer.truncateToTokens(null, 100)).isNull();
        }

        @Test
        void returnsFullTextWhenWithinBudget() {
            String text = "short text";
            assertThat(Tokenizer.truncateToTokens(text, 100)).isEqualTo(text);
        }

        @Test
        void truncatesTextExceedingBudget() {
            // 300 chars / 3 chars_per_token = 100 tokens; truncate to 50 tokens -> 150 chars + "..."
            String longText = "a".repeat(300);
            String result = Tokenizer.truncateToTokens(longText, 50);
            assertThat(result.length()).isEqualTo(153); // 150 + 3 for "..."
            assertThat(result).endsWith("...");
        }
    }

    @Nested
    class ExceedsBudget {

        @Test
        void returnsTrueWhenExceeding() {
            assertThat(Tokenizer.exceedsBudget("abcdefghi", 2)).isTrue(); // 3 tokens > 2 budget
        }

        @Test
        void returnsFalseWhenWithin() {
            assertThat(Tokenizer.exceedsBudget("abcdefghi", 3)).isFalse(); // 3 tokens <= 3 budget
        }

        @Test
        void handlesNullText() {
            assertThat(Tokenizer.exceedsBudget(null, 100)).isFalse();
        }

        @Test
        void handlesEmptyText() {
            assertThat(Tokenizer.exceedsBudget("", 100)).isFalse();
        }
    }
}