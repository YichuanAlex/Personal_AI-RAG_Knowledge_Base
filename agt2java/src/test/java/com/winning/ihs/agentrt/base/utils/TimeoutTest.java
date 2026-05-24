package com.winning.ihs.agentrt.base.utils;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Nested;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Mirrors TS test/util/timeout.test.ts 1:1.
 * Java Timeout returns CompletableFuture; uses RuntimeException for timeout.
 */
class TimeoutTest {

    @Nested
    class WithTimeout {

        @Test
        void shouldResolveWhenPromiseCompletesBeforeTimeout() throws Exception {
            CompletableFuture<String> fastPromise = CompletableFuture.supplyAsync(() -> {
                try { Thread.sleep(10); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                return "fast";
            });

            String result = Timeout.withPromise(fastPromise, 100).get();
            assertThat(result).isEqualTo("fast");
        }

        @Test
        void shouldRejectWhenPromiseExceedsTimeout() {
            CompletableFuture<String> slowPromise = CompletableFuture.supplyAsync(() -> {
                try { Thread.sleep(200); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                return "slow";
            });

            assertThatThrownBy(() -> Timeout.withPromise(slowPromise, 50).get())
                    .isInstanceOf(ExecutionException.class)
                    .hasCauseInstanceOf(RuntimeException.class)
                    .hasMessageContaining("Operation timed out after 50ms");
        }
    }
}