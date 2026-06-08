package com.winning.ihs.agentrt.core.mcpsdk;

import org.junit.jupiter.api.*;

import java.lang.reflect.Field;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/**
    * McpCircuitBreaker 单元测试 — 覆盖三态熔断状态机的全部转换路径
    * 状态转换：
    * CLOSED ──连续失败 threshold 次──▶ OPEN
    * OPEN ──冷却 cooldownMs 后──────▶ HALF_OPEN
    * HALF_OPEN ──探测调用成功────────▶ CLOSED
    * HALF_OPEN ──探测调用失败────────▶ OPEN
 */
class McpCircuitBreakerTest {

    private McpCircuitBreaker breaker;

    @BeforeEach
    void setUp() {
        // threshold=3, cooldown=1000ms（测试友好）
        breaker = new McpCircuitBreaker("test-server", 3, 1000);
    }

    // ===== 初始状态 =====

    @Nested
    @DisplayName("初始状态")
    class InitialState {

        @Test
        @DisplayName("初始状态为 CLOSED")
        void initialStateIsClosed() {
            assertThat(breaker.getState()).isEqualTo(McpCircuitBreaker.State.CLOSED);
        }

        @Test
        @DisplayName("初始连续失败次数为 0")
        void initialFailuresIsZero() {
            assertThat(breaker.getConsecutiveFailures()).isEqualTo(0);
        }

        @Test
        @DisplayName("CLOSED 状态下 allowCall 返回 true")
        void closedAllowsCall() {
            assertThat(breaker.allowCall()).isTrue();
        }
    }

    // ===== CLOSED → OPEN =====

    @Nested
    @DisplayName("CLOSED → OPEN 转换")
    class ClosedToOpen {

        @Test
        @DisplayName("单次失败不触发熔断")
        void singleFailureDoesNotTrip() {
            breaker.recordFailure();
            assertThat(breaker.getState()).isEqualTo(McpCircuitBreaker.State.CLOSED);
            assertThat(breaker.getConsecutiveFailures()).isEqualTo(1);
            assertThat(breaker.allowCall()).isTrue();
        }

        @Test
        @DisplayName("连续失败 threshold 次后触发熔断")
        void consecutiveFailuresTripBreaker() {
            breaker.recordFailure();
            breaker.recordFailure();
            assertThat(breaker.getState()).isEqualTo(McpCircuitBreaker.State.CLOSED);

            breaker.recordFailure(); // 第 3 次
            assertThat(breaker.getState()).isEqualTo(McpCircuitBreaker.State.OPEN);
            assertThat(breaker.getConsecutiveFailures()).isEqualTo(3);
        }

        @Test
        @DisplayName("中间穿插成功不会累计失败")
        void successResetsFailureCount() {
            breaker.recordFailure();
            breaker.recordFailure();
            breaker.recordSuccess(); // 重置
            assertThat(breaker.getConsecutiveFailures()).isEqualTo(0);
            assertThat(breaker.getState()).isEqualTo(McpCircuitBreaker.State.CLOSED);

            // 再失败 2 次不会熔断
            breaker.recordFailure();
            breaker.recordFailure();
            assertThat(breaker.getState()).isEqualTo(McpCircuitBreaker.State.CLOSED);
            assertThat(breaker.getConsecutiveFailures()).isEqualTo(2);
        }

        @Test
        @DisplayName("OPEN 状态 allowCall 返回 false（冷却期内）")
        void openBlocksCall() {
            tripBreaker();
            assertThat(breaker.allowCall()).isFalse();
        }
    }

    // ===== OPEN → HALF_OPEN =====

    @Nested
    @DisplayName("OPEN → HALF_OPEN 转换")
    class OpenToHalfOpen {

        @Test
        @DisplayName("冷却期过后 allowCall 返回 true 并进入 HALF_OPEN")
        void cooldownTransitionsToHalfOpen() throws Exception {
            tripBreaker();
            assertThat(breaker.getState()).isEqualTo(McpCircuitBreaker.State.OPEN);

            // 模拟冷却期已过：把 openedAt 设为 2 秒前
            setOpenedAt(breaker, Instant.now().minusMillis(2000));

            assertThat(breaker.allowCall()).isTrue();
            assertThat(breaker.getState()).isEqualTo(McpCircuitBreaker.State.HALF_OPEN);
        }

        @Test
        @DisplayName("HALF_OPEN 状态下第二次 allowCall 返回 false（只允许一次探测）")
        void halfOpenBlocksSecondCall() throws Exception {
            tripBreaker();
            setOpenedAt(breaker, Instant.now().minusMillis(2000));

            // 第一次探测允许
            assertThat(breaker.allowCall()).isTrue();
            assertThat(breaker.getState()).isEqualTo(McpCircuitBreaker.State.HALF_OPEN);

            // 第二次探测被拒
            assertThat(breaker.allowCall()).isFalse();
        }
    }

    // ===== HALF_OPEN → CLOSED（探测成功） =====

    @Nested
    @DisplayName("HALF_OPEN → CLOSED 转换")
    class HalfOpenToClosed {

        @Test
        @DisplayName("探测成功恢复为 CLOSED 并重置失败计数")
        void probeSuccessResetsToClosed() throws Exception {
            tripBreaker();
            setOpenedAt(breaker, Instant.now().minusMillis(2000));
            breaker.allowCall(); // → HALF_OPEN

            breaker.recordSuccess();
            assertThat(breaker.getState()).isEqualTo(McpCircuitBreaker.State.CLOSED);
            assertThat(breaker.getConsecutiveFailures()).isEqualTo(0);
        }
    }

    // ===== HALF_OPEN → OPEN（探测失败） =====

    @Nested
    @DisplayName("HALF_OPEN → OPEN 转换")
    class HalfOpenReopen {

        @Test
        @DisplayName("探测失败重新熔断")
        void probeFailureReopensBreaker() throws Exception {
            tripBreaker();
            setOpenedAt(breaker, Instant.now().minusMillis(2000));
            breaker.allowCall(); // → HALF_OPEN

            breaker.recordFailure();
            assertThat(breaker.getState()).isEqualTo(McpCircuitBreaker.State.OPEN);
        }

        @Test
        @DisplayName("重新熔断后冷却期重新计时")
        void reopenedBreakerResetsCooldown() throws Exception {
            tripBreaker();
            setOpenedAt(breaker, Instant.now().minusMillis(2000));
            breaker.allowCall(); // → HALF_OPEN
            breaker.recordFailure(); // → OPEN

            // 刚重新打开，冷却期未过
            assertThat(breaker.allowCall()).isFalse();
        }
    }

    // ===== getFailureMessage =====

    @Nested
    @DisplayName("错误消息")
    class FailureMessage {

        @Test
        @DisplayName("包含 server 名称")
        void messageContainsServerName() {
            tripBreaker();
            String msg = breaker.getFailureMessage();
            assertThat(msg).contains("test-server");
        }

        @Test
        @DisplayName("包含剩余冷却时间")
        void messageContainsRetryInfo() {
            tripBreaker();
            String msg = breaker.getFailureMessage();
            assertThat(msg).contains("circuit breaker open");
            assertThat(msg).contains("retry in");
        }

        @Test
        @DisplayName("未熔断时 remainingMs 使用默认值")
        void messageWhenNotTripped() {
            // openedAt 为 null
            String msg = breaker.getFailureMessage();
            assertThat(msg).contains("test-server");
        }
    }

    // ===== recordSuccess 在任何状态下都重置 =====

    @Nested
    @DisplayName("recordSuccess 重置行为")
    class RecordSuccess {

        @Test
        @DisplayName("CLOSED 状态下 recordSuccess 保持 CLOSED")
        void successInClosedStaysClosed() {
            breaker.recordFailure();
            breaker.recordSuccess();
            assertThat(breaker.getState()).isEqualTo(McpCircuitBreaker.State.CLOSED);
            assertThat(breaker.getConsecutiveFailures()).isEqualTo(0);
        }

        @Test
        @DisplayName("OPEN 状态下 recordSuccess 恢复为 CLOSED")
        void successInOpenResetsToClosed() {
            tripBreaker();
            breaker.recordSuccess();
            assertThat(breaker.getState()).isEqualTo(McpCircuitBreaker.State.CLOSED);
            assertThat(breaker.getConsecutiveFailures()).isEqualTo(0);
        }
    }

    // ===== 边界值 =====

    @Nested
    @DisplayName("边界值测试")
    class EdgeCases {

        @Test
        @DisplayName("threshold=1 时单次失败即熔断")
        void thresholdOneTripsImmediately() {
            McpCircuitBreaker cb = new McpCircuitBreaker("strict", 1, 500);
            cb.recordFailure();
            assertThat(cb.getState()).isEqualTo(McpCircuitBreaker.State.OPEN);
        }

        @Test
        @DisplayName("cooldown=0 时立即进入 HALF_OPEN")
        void zeroCooldownAllowsImmediateProbe() {
            McpCircuitBreaker cb = new McpCircuitBreaker("fast", 2, 0);
            cb.recordFailure();
            cb.recordFailure();
            assertThat(cb.getState()).isEqualTo(McpCircuitBreaker.State.OPEN);

            // cooldown=0 → 立刻可以探测
            assertThat(cb.allowCall()).isTrue();
            assertThat(cb.getState()).isEqualTo(McpCircuitBreaker.State.HALF_OPEN);
        }

        @Test
        @DisplayName("完整循环：CLOSED → OPEN → HALF_OPEN → CLOSED")
        void fullCycle() throws Exception {
            // CLOSED: 正常工作
            assertThat(breaker.allowCall()).isTrue();

            // 连续失败 → OPEN
            tripBreaker();
            assertThat(breaker.allowCall()).isFalse();

            // 冷却期过 → HALF_OPEN
            setOpenedAt(breaker, Instant.now().minusMillis(2000));
            assertThat(breaker.allowCall()).isTrue();
            assertThat(breaker.getState()).isEqualTo(McpCircuitBreaker.State.HALF_OPEN);

            // 探测成功 → CLOSED
            breaker.recordSuccess();
            assertThat(breaker.getState()).isEqualTo(McpCircuitBreaker.State.CLOSED);
            assertThat(breaker.allowCall()).isTrue();
        }

        @Test
        @DisplayName("完整循环：CLOSED → OPEN → HALF_OPEN → OPEN（探测失败）")
        void fullCycleWithProbeFailure() throws Exception {
            tripBreaker();
            setOpenedAt(breaker, Instant.now().minusMillis(2000));
            breaker.allowCall(); // → HALF_OPEN

            // 探测失败 → 重新 OPEN
            breaker.recordFailure();
            assertThat(breaker.getState()).isEqualTo(McpCircuitBreaker.State.OPEN);
            assertThat(breaker.allowCall()).isFalse();
        }
    }

    // ===== Helpers =====

    /** 连续失败 3 次使断路器进入 OPEN */
    private void tripBreaker() {
        breaker.recordFailure();
        breaker.recordFailure();
        breaker.recordFailure();
    }

    /** 通过反射修改 openedAt 以模拟时间流逝 */
    private static void setOpenedAt(McpCircuitBreaker cb, Instant instant) throws Exception {
        Field f = McpCircuitBreaker.class.getDeclaredField("openedAt");
        f.setAccessible(true);
        f.set(cb, instant);
    }
}
