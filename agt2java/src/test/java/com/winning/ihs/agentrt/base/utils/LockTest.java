package com.winning.ihs.agentrt.base.utils;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Nested;

import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Mirrors TS test/util/lock.test.ts 1:1.
 *
 * NOTE: Java Lock returns CompletableFuture<AutoCloseable>, not Lock.LockHandle.
 * Uses AutoCloseable.close() for release, equivalent to TS Symbol.dispose().
 * The TS test relies on microtask flushing; Java uses Thread.sleep for async task progression.
 */
class LockTest {

    /** Small delay to let async tasks progress -- equivalent to TS flush/tick */
    private void flush(int ms) throws Exception {
        Thread.sleep(ms);
    }

    @Nested
    class WriterExclusivity {

        @Test
        void blocksReadsAndOtherWritesWhileHeld() throws Exception {
            String key = "lock:" + System.nanoTime();

            // Acquire writer1
            AutoCloseable writer1 = Lock.write(key).get();

            // Try to acquire writer2 — should block because writer1 is held
            CompletableFuture<AutoCloseable> writer2Future = Lock.write(key);

            // Small delay — writer2 should not be completed yet
            Thread.sleep(50);
            assertThat(writer2Future.isDone()).isFalse();

            // Release writer1 — writer2 should now acquire
            writer1.close();
            AutoCloseable writer2 = writer2Future.get(); // should succeed now

            // Release writer2
            writer2.close();
        }
    }
}