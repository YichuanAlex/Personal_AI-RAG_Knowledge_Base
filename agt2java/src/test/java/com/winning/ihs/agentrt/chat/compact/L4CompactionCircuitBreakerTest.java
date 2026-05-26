package com.winning.ihs.agentrt.chat.compact;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("L4CompactionCircuitBreaker 测试")
class L4CompactionCircuitBreakerTest {

    @Nested
    @DisplayName("初始状态")
    class InitialState {

        @Test
        @DisplayName("熔断器初始为 CLOSED 状态，允许执行")
        void initiallyClosed() {
            L4CompactionCircuitBreaker breaker = new L4CompactionCircuitBreaker(3);

            assertThat(breaker.getState()).isEqualTo(L4CompactionCircuitBreaker.CircuitState.CLOSED);
            assertThat(breaker.allow()).isTrue();
            assertThat(breaker.getConsecutiveFailures()).isEqualTo(0);
        }

        @Test
        @DisplayName("默认构造器阈值为 3")
        void defaultConstructor() {
            L4CompactionCircuitBreaker breaker = new L4CompactionCircuitBreaker();

            assertThat(breaker.getState()).isEqualTo(L4CompactionCircuitBreaker.CircuitState.CLOSED);
            assertThat(breaker.allow()).isTrue();
        }
    }

    @Nested
    @DisplayName("连续失败后状态变化")
    class OpenAfterFailures {

        private L4CompactionCircuitBreaker breaker;

        @BeforeEach
        void setUp() {
            breaker = new L4CompactionCircuitBreaker(3);
        }

        @Test
        @DisplayName("连续失败 3 次后转为 OPEN 状态")
        void openAfterThreeFailures() {
            breaker.recordFailure(); // 1
            assertThat(breaker.getState()).isEqualTo(L4CompactionCircuitBreaker.CircuitState.CLOSED);
            assertThat(breaker.allow()).isTrue();

            breaker.recordFailure(); // 2
            assertThat(breaker.getState()).isEqualTo(L4CompactionCircuitBreaker.CircuitState.CLOSED);
            assertThat(breaker.allow()).isTrue();

            breaker.recordFailure(); // 3 → OPEN
            assertThat(breaker.getState()).isEqualTo(L4CompactionCircuitBreaker.CircuitState.OPEN);
            assertThat(breaker.getConsecutiveFailures()).isEqualTo(3);
        }

        @Test
        @DisplayName("OPEN 状态下 allow() 自动转为 HALF_OPEN 并允许一次试探")
        void openAutoTransitionsToHalfOpen() {
            breaker.recordFailure();
            breaker.recordFailure();
            breaker.recordFailure(); // → OPEN

            assertThat(breaker.getState()).isEqualTo(L4CompactionCircuitBreaker.CircuitState.OPEN);

            // allow() 会从 OPEN 自动转为 HALF_OPEN 并返回 true
            assertThat(breaker.allow()).isTrue();
            assertThat(breaker.getState()).isEqualTo(L4CompactionCircuitBreaker.CircuitState.HALF_OPEN);
        }
    }

    @Nested
    @DisplayName("成功后重置")
    class ResetOnSuccess {

        private L4CompactionCircuitBreaker breaker;

        @BeforeEach
        void setUp() {
            breaker = new L4CompactionCircuitBreaker(3);
        }

        @Test
        @DisplayName("成功后重置计数器并回到 CLOSED 状态")
        void resetOnSuccess() {
            breaker.recordFailure(); // 1
            breaker.recordFailure(); // 2
            assertThat(breaker.getConsecutiveFailures()).isEqualTo(2);

            breaker.recordSuccess();
            assertThat(breaker.getState()).isEqualTo(L4CompactionCircuitBreaker.CircuitState.CLOSED);
            assertThat(breaker.allow()).isTrue();
            assertThat(breaker.getConsecutiveFailures()).isEqualTo(0);
        }

        @Test
        @DisplayName("HALF_OPEN 试探成功 → CLOSED")
        void halfOpenSuccessToClosed() {
            breaker.recordFailure(); // 1
            breaker.recordFailure(); // 2
            breaker.recordFailure(); // 3 → OPEN
            assertThat(breaker.allow()).isTrue(); // → HALF_OPEN
            assertThat(breaker.getState()).isEqualTo(L4CompactionCircuitBreaker.CircuitState.HALF_OPEN);

            breaker.recordSuccess(); // → CLOSED
            assertThat(breaker.getState()).isEqualTo(L4CompactionCircuitBreaker.CircuitState.CLOSED);
            assertThat(breaker.getConsecutiveFailures()).isEqualTo(0);
        }

        @Test
        @DisplayName("HALF_OPEN 试探失败 → 回到 OPEN")
        void halfOpenFailureToOpen() {
            breaker.recordFailure(); // 1
            breaker.recordFailure(); // 2
            breaker.recordFailure(); // 3 → OPEN
            assertThat(breaker.allow()).isTrue(); // → HALF_OPEN

            breaker.recordFailure(); // HALF_OPEN 失败 → OPEN
            assertThat(breaker.getState()).isEqualTo(L4CompactionCircuitBreaker.CircuitState.OPEN);
        }
    }

    @Nested
    @DisplayName("手动重置")
    class ManualReset {

        private L4CompactionCircuitBreaker breaker;

        @BeforeEach
        void setUp() {
            breaker = new L4CompactionCircuitBreaker(3);
        }

        @Test
        @DisplayName("手动重置回到 CLOSED 并清零计数")
        void manualReset() {
            breaker.recordFailure();
            breaker.recordFailure();
            breaker.recordFailure(); // → OPEN
            assertThat(breaker.getState()).isEqualTo(L4CompactionCircuitBreaker.CircuitState.OPEN);

            breaker.reset();
            assertThat(breaker.getState()).isEqualTo(L4CompactionCircuitBreaker.CircuitState.CLOSED);
            assertThat(breaker.allow()).isTrue();
            assertThat(breaker.getConsecutiveFailures()).isEqualTo(0);
        }
    }

    @Nested
    @DisplayName("边界条件")
    class EdgeCases {

        @Test
        @DisplayName("maxFailures=1 时，一次失败即 OPEN")
        void oneFailureThreshold() {
            L4CompactionCircuitBreaker breaker = new L4CompactionCircuitBreaker(1);

            assertThat(breaker.allow()).isTrue();

            breaker.recordFailure(); // → OPEN
            assertThat(breaker.getState()).isEqualTo(L4CompactionCircuitBreaker.CircuitState.OPEN);
        }

        @Test
        @DisplayName("成功与失败交替不会误触发")
        void alternatingSuccessAndFailure() {
            L4CompactionCircuitBreaker breaker = new L4CompactionCircuitBreaker(3);

            breaker.recordFailure(); // 1
            breaker.recordSuccess(); // 重置
            breaker.recordFailure(); // 1
            breaker.recordSuccess(); // 重置
            breaker.recordFailure(); // 1

            assertThat(breaker.getState()).isEqualTo(L4CompactionCircuitBreaker.CircuitState.CLOSED);
            assertThat(breaker.getConsecutiveFailures()).isEqualTo(1);
        }
    }
}