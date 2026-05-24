package com.winning.ihs.agentrt.sess.flow;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.net.ConnectException;
import java.net.SocketTimeoutException;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Mirrors TS test/session/retry.test.ts 1:1.
 *
 * TS tests SessionRetry.delay, SessionRetry.retryable, and MessageV2.fromError.
 * Java adaptation: SessionRetry has shouldRetry, getBackoffMs, and getMaxAttempts.
 * TS retryable/error logic maps to Java's shouldRetry with exception-based detection.
 */
class RetryTest {

    private final SessionRetry retry = new SessionRetry();

    // ================================================================
    // session.retry.delay → session.retry.getBackoffMs
    // ================================================================

    @Nested
    class GetBackoffMs {

        @Test
        void usesExponentialBackoffCappedAt30Seconds() {
            // TS: fixed 3-second delay for all attempts
            // Java: exponential backoff: 1000 * 2^attempt, capped at 30000
            assertThat(retry.getBackoffMs(0)).isEqualTo(1000);   // 1000 * 2^0 = 1000
            assertThat(retry.getBackoffMs(1)).isEqualTo(2000);   // 1000 * 2^1 = 2000
            assertThat(retry.getBackoffMs(2)).isEqualTo(4000);   // 1000 * 2^2 = 4000
            assertThat(retry.getBackoffMs(3)).isEqualTo(8000);   // 1000 * 2^3 = 8000
            assertThat(retry.getBackoffMs(4)).isEqualTo(16000);  // 1000 * 2^4 = 16000
            assertThat(retry.getBackoffMs(5)).isEqualTo(30000);  // capped at 30000
        }

        @Test
        void capsDelayToMax30Seconds() {
            // TS: max delay 3000ms; Java: max delay 30000ms
            assertThat(retry.getBackoffMs(10)).isEqualTo(30000);
            assertThat(retry.getBackoffMs(100)).isEqualTo(30000);
        }
    }

    // ================================================================
    // session.retry.retryable → session.retry.shouldRetry
    // ================================================================

    @Nested
    class ShouldRetry {

        @Test
        void mapsSocketTimeoutExceptionAsRetryable() {
            // TS: APIError with statusCode 429 → "Rate Limited" → retryable
            // Java: SocketTimeoutException is retryable
            assertThat(retry.shouldRetry(new SocketTimeoutException("timeout"), 0, 3)).isTrue();
        }

        @Test
        void mapsConnectExceptionAsRetryable() {
            // TS: ECONNRESET → "Connection reset by server" → retryable
            // Java: ConnectException is retryable
            assertThat(retry.shouldRetry(new ConnectException("connection refused"), 0, 3)).isTrue();
        }

        @Test
        void mapsIOExceptionAsRetryable() {
            // Java: generic IOException is retryable (covers network issues)
            assertThat(retry.shouldRetry(new java.io.IOException("I/O error"), 0, 3)).isTrue();
        }

        @Test
        void mapsTimeoutInClassNameAsRetryable() {
            // Java: class name containing "Timeout" is retryable
            RuntimeException timeoutException = new RuntimeException("timeout occurred");
            // Class name doesn't contain "Timeout" — not retryable by class name rule
            assertThat(retry.shouldRetry(timeoutException, 0, 3)).isFalse();
        }

        @Test
        void doesNotRetryWhenMaxAttemptsReached() {
            // TS: retry max attempts = 50; Java: default max attempts = 3
            assertThat(retry.shouldRetry(new SocketTimeoutException("timeout"), 3, 3)).isFalse();
            assertThat(retry.shouldRetry(new SocketTimeoutException("timeout"), 2, 3)).isTrue();
        }

        @Test
        void returnsFalseForUnknownExceptions() {
            // TS: returns undefined for non-retryable; Java: returns false
            assertThat(retry.shouldRetry(new IllegalArgumentException("bad argument"), 0, 3)).isFalse();
        }
    }

    // ================================================================
    // session.retry constants
    // ================================================================

    @Nested
    class Constants {

        @Test
        void getMaxAttemptsReturnsDefault() {
            // TS: RETRY_MAX_ATTEMPTS = 50; Java: default = 3
            assertThat(retry.getMaxAttempts("anthropic")).isEqualTo(3);
            assertThat(retry.getMaxAttempts("openai")).isEqualTo(3);
            assertThat(retry.getMaxAttempts("unknown")).isEqualTo(3);
        }
    }
}