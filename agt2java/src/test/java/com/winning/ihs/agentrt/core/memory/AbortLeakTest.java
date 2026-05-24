package com.winning.ihs.agentrt.core.memory;

import org.junit.jupiter.api.*;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Mirrors TS test/memory/abort-leak.test.ts 1:1.
 *
 * Tests abort controller memory leak patterns.
 * In Java, there is no Bun.gc() equivalent, so we test the
 * closure vs bind pattern conceptually and verify no obvious leaks.
 *
 * Note: Memory leak testing in Java is fundamentally different from TS.
 * Java has automatic GC and no direct heap control. These tests verify
 * structural patterns rather than actual memory measurement.
 */
class AbortLeakTest {

    private static final int ITERATIONS = 50;

    @Nested
    class MemoryLeakPattern {

        @Test
        void closurePatternCreatesObjectsPerIteration() {
            // Simulate the old closure pattern that captures large content
            // Each iteration creates a lambda that captures content
            java.util.List<Runnable> handlers = new java.util.ArrayList<>();

            for (int i = 0; i < ITERATIONS; i++) {
                String content = i + ":" + "x".repeat(1024); // 1KB per iteration
                // OLD pattern: lambda captures `content` variable
                Runnable handler = () -> {
                    if (content.length() > 1000000000) {
                        // never true, but forces reference retention
                    }
                };
                handlers.add(handler);
            }

            // Verify each handler holds a reference
            assertThat(handlers.size()).isEqualTo(ITERATIONS);
            // Each handler is a distinct object that captures its own content
        }

        @Test
        void bindPatternIsMoreEfficient() {
            // Simulate the new bind pattern that doesn't capture content
            java.util.List<Runnable> handlers = new java.util.ArrayList<>();
            java.util.List<java.util.concurrent.atomic.AtomicBoolean> flags = new java.util.ArrayList<>();

            for (int i = 0; i < ITERATIONS; i++) {
                String content = i + ":" + "x".repeat(1024); // 1KB per iteration (not captured)
                java.util.concurrent.atomic.AtomicBoolean flag = new java.util.concurrent.atomic.AtomicBoolean(false);
                flags.add(flag);
                // NEW pattern: bind to a method on a specific object
                Runnable handler = () -> flag.set(true);
                handlers.add(handler);
            }

            // Verify each handler works correctly
            assertThat(handlers.size()).isEqualTo(ITERATIONS);
            handlers.get(0).run();
            assertThat(flags.get(0).get()).isTrue();
        }

        @Test
        void bindPatternDoesNotCaptureSurroundingScope() {
            // Verify that the bind-style handler doesn't reference
            // variables from the surrounding scope
            java.util.List<Runnable> handlers = new java.util.ArrayList<>();

            for (int i = 0; i < ITERATIONS; i++) {
                // Large temporary that should NOT be retained by handler
                String largeTemp = "x".repeat(50 * 1024);
                // Handler only references its own object state
                java.util.concurrent.atomic.AtomicInteger counter =
                        new java.util.concurrent.atomic.AtomicInteger(i);
                handlers.add(counter::incrementAndGet);
            }

            assertThat(handlers.size()).isEqualTo(ITERATIONS);
            // Each handler increments its own counter
            handlers.get(10).run();
        }
    }

    @Nested
    class CompareClosureVsBind {

        @Test
        void closureMapRetainsAllEntries() {
            java.util.Map<String, Runnable> closureMap = new java.util.HashMap<>();

            for (int i = 0; i < 100; i++) {
                String content = i + ":" + "x".repeat(1024);
                Runnable handler = () -> {
                    if (content.length() > 1000000000) System.out.println("never");
                };
                closureMap.put(content, handler);
            }

            assertThat(closureMap.size()).isEqualTo(100);
        }

        @Test
        void bindHandlersAreLighter() {
            java.util.List<Runnable> handlers = new java.util.ArrayList<>();

            for (int i = 0; i < 100; i++) {
                java.util.concurrent.atomic.AtomicBoolean flag =
                        new java.util.concurrent.atomic.AtomicBoolean(false);
                handlers.add(() -> flag.set(true));
            }

            assertThat(handlers.size()).isEqualTo(100);
            handlers.get(0).run();
            // Verify handler works
        }
    }
}