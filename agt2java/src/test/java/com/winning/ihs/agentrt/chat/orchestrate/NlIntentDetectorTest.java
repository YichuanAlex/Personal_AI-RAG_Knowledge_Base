package com.winning.ihs.agentrt.chat.orchestrate;

import com.winning.ihs.agentrt.sess.content.ExecutionIntent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * NlIntentDetector 单元测试 — 规则层关键词意图检测。
 */
class NlIntentDetectorTest {

    @Test
    @DisplayName("含执行关键词「并执行」→ autoExecute=true")
    void testExecuteHintZh() {
        ExecutionIntent.Info intent = NlIntentDetector.detect("帮我生成三个待办并自动执行", "build", "s1");
        assertNotNull(intent);
        assertTrue(intent.isAutoExecute());
        assertEquals(ExecutionIntent.Trigger.NL_AUTO, intent.getTrigger());
        assertEquals(ExecutionIntent.Scope.ALL, intent.getScope());
    }

    @Test
    @DisplayName("含执行关键词「开始执行」→ autoExecute=true")
    void testExecuteHintStart() {
        ExecutionIntent.Info intent = NlIntentDetector.detect("开始执行待办", "build", "s2");
        assertNotNull(intent);
        assertTrue(intent.isAutoExecute());
    }

    @Test
    @DisplayName("含「随机」+ 执行关键词 → scope=RANDOM, count=3")
    void testRandomScope() {
        ExecutionIntent.Info intent = NlIntentDetector.detect("随机完成三个待办并自动执行", "build", "s3");
        assertNotNull(intent);
        assertTrue(intent.isAutoExecute());
        assertEquals(ExecutionIntent.Scope.RANDOM, intent.getScope());
        assertEquals(3, intent.getCount());
    }

    @Test
    @DisplayName("含英文执行关键词 → autoExecute=true")
    void testExecuteHintEn() {
        ExecutionIntent.Info intent = NlIntentDetector.detect("execute all todos", "build", "s4");
        assertNotNull(intent);
        assertTrue(intent.isAutoExecute());
    }

    @Test
    @DisplayName("含仅生成关键词「生成」→ autoExecute=false")
    void testGenerateOnlyHint() {
        ExecutionIntent.Info intent = NlIntentDetector.detect("帮我生成三个待办", "build", "s5");
        assertNotNull(intent);
        assertFalse(intent.isAutoExecute());
    }

    @Test
    @DisplayName("含仅生成关键词「列出」→ autoExecute=false")
    void testGenerateOnlyList() {
        ExecutionIntent.Info intent = NlIntentDetector.detect("列出待办", "build", "s6");
        assertNotNull(intent);
        assertFalse(intent.isAutoExecute());
    }

    @Test
    @DisplayName("不含关键词 → null（不干预）")
    void testNoKeywords() {
        ExecutionIntent.Info intent = NlIntentDetector.detect("你好，请帮我做这个项目", "build", "s7");
        assertNull(intent);
    }

    @Test
    @DisplayName("plan 智能体的消息 → null（跳过检测）")
    void testPlanAgentSkipped() {
        ExecutionIntent.Info intent = NlIntentDetector.detect("生成三个待办并自动执行", "plan", "s8");
        assertNull(intent);
    }

    @Test
    @DisplayName("中文数字提取：三个 → count=3")
    void testCnNumberThree() {
        ExecutionIntent.Info intent = NlIntentDetector.detect("随机完成三个待办并自动执行", "build", "s9");
        assertNotNull(intent);
        assertEquals(3, intent.getCount());
    }

    @Test
    @DisplayName("阿拉伯数字提取：5 → count=5")
    void testArabicNumber() {
        ExecutionIntent.Info intent = NlIntentDetector.detect("随机完成5个待办并自动执行", "build", "s10");
        assertNotNull(intent);
        assertEquals(5, intent.getCount());
    }

    @Test
    @DisplayName("空文本 → null")
    void testEmptyText() {
        ExecutionIntent.Info intent = NlIntentDetector.detect("", "build", "s11");
        assertNull(intent);
    }

    @Test
    @DisplayName("否定执行词「不要开始执行」→ 不触发 autoExecute")
    void testNegatedExecuteHint() {
        ExecutionIntent.Info intent = NlIntentDetector.detect("只写入待办，不要开始执行", "build", "s-neg");
        assertTrue(intent == null || !intent.isAutoExecute());
    }

    @Test
    @DisplayName("plan_enter/plan_exit 链路 → 不写入 NL 自动执行意图")
    void testPlanFlowSkipsNlAutoExecute() {
        ExecutionIntent.Info intent = NlIntentDetector.detect(
                "请调用 plan_enter 进入规划模式。生成三个待办，输出 Ok1，OK2，OK3，然后执行plan_exit;",
                "build",
                "s-plan");
        assertNull(intent);
    }

    @Test
    void testNullText() {
        ExecutionIntent.Info intent = NlIntentDetector.detect(null, "build", "s12");
        assertNull(intent);
    }
}
