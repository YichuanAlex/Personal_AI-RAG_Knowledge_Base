package com.winning.ihs.agentrt.base.utils;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Nested;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Mirrors TS test/util/lazy.test.ts 1:1.
 *
 * NOTE: Java Lazy.value() returns LazyValue<T> (with get/reset/isInitialized),
 * not a bare Supplier. Tests are adapted accordingly.
 */
class LazyTest {

    @Nested
    class LazyValue {

        @Test
        void shouldCallFunctionOnlyOnce() {
            AtomicInteger callCount = new AtomicInteger(0);
            Supplier<String> getValue = () -> {
                callCount.incrementAndGet();
                return "expensive value";
            };

            Lazy.LazyValue<String> lazyValue = Lazy.value(getValue);

            assertThat(callCount.get()).isEqualTo(0);
            assertThat(lazyValue.isInitialized()).isFalse();

            String result1 = lazyValue.get();
            assertThat(result1).isEqualTo("expensive value");
            assertThat(callCount.get()).isEqualTo(1);
            assertThat(lazyValue.isInitialized()).isTrue();

            String result2 = lazyValue.get();
            assertThat(result2).isEqualTo("expensive value");
            assertThat(callCount.get()).isEqualTo(1); // still 1 — cached
        }

        @Test
        void shouldPreserveTheSameReference() {
            Object obj = new Object();
            Lazy.LazyValue<Object> lazyObj = Lazy.value(() -> obj);

            Object result1 = lazyObj.get();
            Object result2 = lazyObj.get();

            assertThat(result1).isSameAs(obj);
            assertThat(result2).isSameAs(obj);
            assertThat(result1).isSameAs(result2);
        }

        @Test
        void shouldWorkWithDifferentReturnTypes() {
            Lazy.LazyValue<String> lazyString = Lazy.value(() -> "string");
            Lazy.LazyValue<Integer> lazyNumber = Lazy.value(() -> 123);
            Lazy.LazyValue<Boolean> lazyBoolean = Lazy.value(() -> true);
            Lazy.LazyValue<Object> lazyNull = Lazy.value(() -> null);

            assertThat(lazyString.get()).isEqualTo("string");
            assertThat(lazyNumber.get()).isEqualTo(123);
            assertThat(lazyBoolean.get()).isTrue();
            assertThat(lazyNull.get()).isNull();
        }
    }
}