package com.winning.ihs.agentrt.core.gurad;

import org.junit.jupiter.api.*;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ToolGuardrail 单元测试 — 覆盖循环护栏的全部检测逻辑。
 *
 * 规则：
 * - 相同工具+参数 SHA256 签名 → 连续失败计数
 * - 第 1-2 次：ALLOW
 * - 第 3-4 次：warn（注入警告但不拦截）
 * - 第 5 次起：blocked（硬拦截）
 * - 成功调用 / 不同参数 → 重置计数
 */
class ToolGuardrailTest {

    private ToolGuardrail guardrail;

    private static final String SESSION = "sess-001";
    private static final String TOOL = "read_file";
    private static final String ARGS = "{\"path\":\"/tmp/test.txt\"}";

    @BeforeEach
    void setUp() {
        guardrail = new ToolGuardrail();
    }

    @AfterEach
    void tearDown() {
        guardrail.clear(SESSION);
    }

    // ===== 基本放行 =====

    @Nested
    @DisplayName("基本放行")
    class BasicAllow {

        @Test
        @DisplayName("首次调用返回 ALLOW")
        void firstCallAllowed() {
            ToolGuardrail.GuardResult result = guardrail.check(SESSION, TOOL, ARGS);
            assertThat(result.blocked()).isFalse();
            assertThat(result.message()).isNull();
        }

        @Test
        @DisplayName("连续调用 2 次仍为 ALLOW")
        void secondCallStillAllowed() {
            guardrail.check(SESSION, TOOL, ARGS);
            ToolGuardrail.GuardResult result = guardrail.check(SESSION, TOOL, ARGS);
            assertThat(result.blocked()).isFalse();
            assertThat(result.message()).isNull();
        }
    }

    // ===== 警告阈值 =====

    @Nested
    @DisplayName("警告阈值（第 3-4 次）")
    class WarningThreshold {

        @Test
        @DisplayName("第 3 次相同输入返回 warn")
        void thirdCallWarns() {
            guardrail.check(SESSION, TOOL, ARGS);
            guardrail.check(SESSION, TOOL, ARGS);
            ToolGuardrail.GuardResult result = guardrail.check(SESSION, TOOL, ARGS);

            assertThat(result.blocked()).isFalse();
            assertThat(result.message()).contains("WARNING");
            assertThat(result.message()).contains("3");
        }

        @Test
        @DisplayName("第 4 次仍然 warn")
        void fourthCallWarns() {
            guardrail.check(SESSION, TOOL, ARGS);
            guardrail.check(SESSION, TOOL, ARGS);
            guardrail.check(SESSION, TOOL, ARGS);
            ToolGuardrail.GuardResult result = guardrail.check(SESSION, TOOL, ARGS);

            assertThat(result.blocked()).isFalse();
            assertThat(result.message()).contains("WARNING");
            assertThat(result.message()).contains("4");
        }
    }

    // ===== 硬拦截阈值 =====

    @Nested
    @DisplayName("硬拦截阈值（第 5 次起）")
    class HardStopThreshold {

        @Test
        @DisplayName("第 5 次相同输入返回 blocked")
        void fifthCallBlocked() {
            for (int i = 0; i < 4; i++) {
                guardrail.check(SESSION, TOOL, ARGS);
            }
            ToolGuardrail.GuardResult result = guardrail.check(SESSION, TOOL, ARGS);

            assertThat(result.blocked()).isTrue();
            assertThat(result.message()).contains("HARD STOP");
            assertThat(result.message()).contains("5");
            assertThat(result.message()).contains(TOOL);
        }

        @Test
        @DisplayName("第 6 次起继续 blocked")
        void sixthCallStillBlocked() {
            for (int i = 0; i < 5; i++) {
                guardrail.check(SESSION, TOOL, ARGS);
            }
            ToolGuardrail.GuardResult result = guardrail.check(SESSION, TOOL, ARGS);

            assertThat(result.blocked()).isTrue();
            assertThat(result.message()).contains("6");
        }
    }

    // ===== 不同参数重置 =====

    @Nested
    @DisplayName("不同参数重置计数")
    class DifferentArgsReset {

        @Test
        @DisplayName("切换参数后计数器重置为 1")
        void differentArgsResetsCounter() {
            guardrail.check(SESSION, TOOL, ARGS);
            guardrail.check(SESSION, TOOL, ARGS);
            // 第 3 次用不同参数
            String newArgs = "{\"path\":\"/other/file.txt\"}";
            ToolGuardrail.GuardResult result = guardrail.check(SESSION, TOOL, newArgs);

            assertThat(result.blocked()).isFalse();
            assertThat(result.message()).isNull(); // ALLOW，计数重置为 1
        }

        @Test
        @DisplayName("切换工具名后计数器重置")
        void differentToolResetsCounter() {
            guardrail.check(SESSION, TOOL, ARGS);
            guardrail.check(SESSION, TOOL, ARGS);
            ToolGuardrail.GuardResult result = guardrail.check(SESSION, "write_file", ARGS);

            assertThat(result.blocked()).isFalse();
            assertThat(result.message()).isNull();
        }
    }

    // ===== recordSuccess 重置 =====

    @Nested
    @DisplayName("recordSuccess 重置")
    class RecordSuccessReset {

        @Test
        @DisplayName("成功调用后计数重置")
        void successResetsCounter() {
            guardrail.check(SESSION, TOOL, ARGS);
            guardrail.check(SESSION, TOOL, ARGS);
            guardrail.check(SESSION, TOOL, ARGS); // warn

            guardrail.recordSuccess(SESSION, TOOL, ARGS); // 重置

            ToolGuardrail.GuardResult result = guardrail.check(SESSION, TOOL, ARGS);
            assertThat(result.blocked()).isFalse();
            assertThat(result.message()).isNull(); // 计数从 1 重新开始
        }

        @Test
        @DisplayName("对不同签名的 recordSuccess 不影响当前计数")
        void successForDifferentSigNoEffect() {
            guardrail.check(SESSION, TOOL, ARGS);
            guardrail.check(SESSION, TOOL, ARGS);

            // 对不同签名调用 recordSuccess
            guardrail.recordSuccess(SESSION, "other_tool", ARGS);

            // 原签名继续计数
            ToolGuardrail.GuardResult result = guardrail.check(SESSION, TOOL, ARGS);
            assertThat(result.blocked()).isFalse();
            assertThat(result.message()).contains("WARNING"); // 第 3 次
        }

        @Test
        @DisplayName("对不存在的 session 调用 recordSuccess 不抛异常")
        void successForNonexistentSession() {
            guardrail.recordSuccess("nonexistent", TOOL, ARGS);
            // 无异常即通过
        }
    }

    // ===== clear 清理 =====

    @Nested
    @DisplayName("clear 清理会话")
    class ClearSession {

        @Test
        @DisplayName("清理后计数重置")
        void clearResetsCounter() {
            guardrail.check(SESSION, TOOL, ARGS);
            guardrail.check(SESSION, TOOL, ARGS);
            guardrail.check(SESSION, TOOL, ARGS); // warn

            guardrail.clear(SESSION);

            ToolGuardrail.GuardResult result = guardrail.check(SESSION, TOOL, ARGS);
            assertThat(result.blocked()).isFalse();
            assertThat(result.message()).isNull(); // 全新会话
        }

        @Test
        @DisplayName("清理不存在的 session 不抛异常")
        void clearNonexistent() {
            guardrail.clear("nonexistent");
            // 无异常即通过
        }
    }

    // ===== 会话隔离 =====

    @Nested
    @DisplayName("会话隔离")
    class SessionIsolation {

        @Test
        @DisplayName("不同会话的计数互不影响")
        void sessionsAreIndependent() {
            String sess1 = "sess-A";
            String sess2 = "sess-B";

            // sess1 失败 4 次
            for (int i = 0; i < 4; i++) {
                guardrail.check(sess1, TOOL, ARGS);
            }

            // sess2 首次调用应为 ALLOW
            ToolGuardrail.GuardResult result = guardrail.check(sess2, TOOL, ARGS);
            assertThat(result.blocked()).isFalse();
            assertThat(result.message()).isNull();

            guardrail.clear(sess1);
            guardrail.clear(sess2);
        }
    }

    // ===== 边界值 =====

    @Nested
    @DisplayName("边界值")
    class EdgeCases {

        @Test
        @DisplayName("null argsJson 不抛异常")
        void nullArgsJson() {
            ToolGuardrail.GuardResult result = guardrail.check(SESSION, TOOL, null);
            assertThat(result).isNotNull();
            assertThat(result.blocked()).isFalse();
        }

        @Test
        @DisplayName("null argsJson 的连续调用也能触发警告")
        void nullArgsRepeatedTriggersWarning() {
            guardrail.check(SESSION, TOOL, null);
            guardrail.check(SESSION, TOOL, null);
            ToolGuardrail.GuardResult result = guardrail.check(SESSION, TOOL, null);

            assertThat(result.message()).contains("WARNING");
        }

        @Test
        @DisplayName("空字符串 args 与 null args 产生相同签名（都转为空串）")
        void emptyVsNullArgsSameSignature() {
            guardrail.check(SESSION, TOOL, null);
            guardrail.check(SESSION, TOOL, null);
            // 空字符串和 null 签名相同 → 计数继续累计
            ToolGuardrail.GuardResult result = guardrail.check(SESSION, TOOL, "");
            assertThat(result.message()).contains("WARNING"); // 第 3 次
        }
    }

    // ===== GuardResult =====

    @Nested
    @DisplayName("GuardResult 静态工厂方法")
    class GuardResultFactory {

        @Test
        @DisplayName("ALLOW 为未拦截且无消息")
        void allowConstant() {
            assertThat(ToolGuardrail.GuardResult.ALLOW.blocked()).isFalse();
            assertThat(ToolGuardrail.GuardResult.ALLOW.message()).isNull();
        }

        @Test
        @DisplayName("blocked 创建拦截结果")
        void blockedFactory() {
            ToolGuardrail.GuardResult r = ToolGuardrail.GuardResult.blocked("stop");
            assertThat(r.blocked()).isTrue();
            assertThat(r.message()).isEqualTo("stop");
        }

        @Test
        @DisplayName("warn 创建警告结果（不拦截）")
        void warnFactory() {
            ToolGuardrail.GuardResult r = ToolGuardrail.GuardResult.warn("careful");
            assertThat(r.blocked()).isFalse();
            assertThat(r.message()).isEqualTo("careful");
        }
    }
}
