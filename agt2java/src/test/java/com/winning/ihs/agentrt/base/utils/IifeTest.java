package com.winning.ihs.agentrt.base.utils;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Nested;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Mirrors TS test/util/iife.test.ts 1:1.
 *
 * NOTE: Java Iife only has Iife.run(Supplier<T>) and Iife.iife(Supplier<T>).
 * The TS async IIFE test (iife(async () => ...)) is adapted: Java uses
 * CompletableFuture.supplyAsync as the async equivalent, wrapped by Iife.run.
 * The "no return" test uses a Supplier that returns null (void in TS maps to
 * null in Java Supplier context).
 */
class IifeTest {

    @Nested
    class IifeRun {

        @Test
        void shouldExecuteFunctionImmediatelyAndReturnResult() {
            AtomicBoolean called = new AtomicBoolean(false);
            Integer result = Iife.run(() -> {
                called.set(true);
                return 42;
            });

            assertThat(called.get()).isTrue();
            assertThat(result).isEqualTo(42);
        }

        @Test
        void shouldWorkWithAsyncFunctions() throws Exception {
            AtomicBoolean called = new AtomicBoolean(false);
            // Java adaptation: Iife.run wraps a CompletableFuture.supplyAsync call
            // (TS: iife(async () => "async result") → Java: Iife.run wraps async supplier)
            String result = Iife.run(() ->
                    java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                        called.set(true);
                        return "async result";
                    }).join()
            );

            assertThat(called.get()).isTrue();
            assertThat(result).isEqualTo("async result");
        }

        @Test
        void shouldHandleFunctionsWithNoReturnValue() {
            AtomicBoolean called = new AtomicBoolean(false);
            Object result = Iife.run(() -> {
                called.set(true);
                return null; // void in TS maps to null in Java Supplier
            });

            assertThat(called.get()).isTrue();
            assertThat(result).isNull();
        }
    }
}