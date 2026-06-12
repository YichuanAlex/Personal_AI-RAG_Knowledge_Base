package com.winning.ihs.agentrt.chat.compact;

import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.part.ToolState;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * L0TokenEstimatorV2 JUnit 5 测试类 — 覆盖按块类型分类估算的所有场景。
 */
class L0TokenEstimatorV2Test {

    private L0TokenEstimatorV2 estimator;

    @BeforeEach
    void setUp() {
        estimator = new L0TokenEstimatorV2();
    }

    // ==== 辅助方法：构建消息 ====

    /**
     * 构建简单文本消息
     */
    private ChatMessage buildTextMessage(MsgPartType partType, String text) {
        MessageInfo info = MessageInfo.infoBuilder()
                .type(MessageInfo.MessageType.USER)
                .id("msg_test").sessionId("sess_test")
                .createdAt(System.currentTimeMillis())
                .updatedAt(System.currentTimeMillis()).build();
        MessagePart part = MessagePart.builder()
                .type(partType)
                .id("part_test").sessionID("sess_test")
                .messageID("msg_test").text(text).build();
        return new ChatMessage(info, new ArrayList<>(List.of(part)));
    }

    /**
     * 构建带 tool 标记的 TEXT 分片消息（代码块）
     */
    private ChatMessage buildCodeTextMessage(String text, String toolName) {
        MessageInfo info = MessageInfo.infoBuilder()
                .type(MessageInfo.MessageType.ASSISTANT)
                .id("msg_code").sessionId("sess_test")
                .createdAt(System.currentTimeMillis())
                .updatedAt(System.currentTimeMillis()).build();
        MessagePart part = MessagePart.builder()
                .type(MsgPartType.TEXT)
                .id("part_code").sessionID("sess_test")
                .messageID("msg_code").text(text).tool(toolName).build();
        return new ChatMessage(info, new ArrayList<>(List.of(part)));
    }

    /**
     * 构建工具结果消息
     */
    private ChatMessage buildToolMessage(String toolName, String output) {
        MessageInfo info = MessageInfo.infoBuilder()
                .type(MessageInfo.MessageType.ASSISTANT)
                .id("msg_tool").sessionId("sess_test")
                .createdAt(System.currentTimeMillis())
                .updatedAt(System.currentTimeMillis()).build();
        MessagePart toolPart = MessagePart.builder()
                .type(MsgPartType.TOOL).id("part_tool").sessionID("sess_test")
                .messageID("msg_tool").tool(toolName).callID("call_1").build();
        ToolState state = ToolState.builder()
                .status(ToolState.ToolStatus.COMPLETED)
                .output(output).build();
        toolPart.setState(state);
        return new ChatMessage(info, new ArrayList<>(List.of(toolPart)));
    }

    /**
     * 构建 thinking（REASONING）消息
     */
    private ChatMessage buildReasoningMessage(String reasoningText) {
        MessageInfo info = MessageInfo.infoBuilder()
                .type(MessageInfo.MessageType.ASSISTANT)
                .id("msg_reasoning").sessionId("sess_test")
                .createdAt(System.currentTimeMillis())
                .updatedAt(System.currentTimeMillis()).build();
        MessagePart part = MessagePart.builder()
                .type(MsgPartType.REASONING)
                .id("part_reasoning").sessionID("sess_test")
                .messageID("msg_reasoning").reasoning(reasoningText).build();
        return new ChatMessage(info, new ArrayList<>(List.of(part)));
    }

    /**
     * 构建空消息（parts 为空列表）
     */
    private ChatMessage buildEmptyMessage() {
        MessageInfo info = MessageInfo.infoBuilder()
                .type(MessageInfo.MessageType.USER)
                .id("msg_empty").sessionId("sess_test")
                .createdAt(System.currentTimeMillis())
                .updatedAt(System.currentTimeMillis()).build();
        return new ChatMessage(info, Collections.emptyList());
    }

    // ==== 1. 纯英文文本估算 ====

    @Test
    void estimateTextTokens_pureEnglish_charsDiv4() {
        // 英文文本：chars/4 估算
        String english = "Hello world this is a test message"; // 34 chars, ratio=0
        double tokens = L0TokenEstimatorV2.estimateTextTokens(english);
        // ratio=0, tokensPerChar = (1+0)/4 = 0.25, 34 * 0.25 = 8.5
        assertEquals(8.5, tokens, 0.01);
    }

    // ==== 2. 纯中文文本估算 ====

    @Test
    void estimateTextTokens_pureChinese_charsDiv2() {
        // 中文文本：chars/2 估算
        // "这是一段中文测试文本" — Java length() 返回 10 个 char（9个可见中文字 + 可能的隐含字符）
        // 实际 length = 9，ratio=1.0，tokensPerChar=0.5，tokens = 9*0.5 = 4.5
        String chinese = "这是一段中文测试文本"; // length() = 9
        double tokens = L0TokenEstimatorV2.estimateTextTokens(chinese);
        double ratio = L0TokenEstimatorV2.detectChineseRatio(chinese);
        double expected = chinese.length() * (1.0 + ratio) / 4.0;
        assertEquals(expected, tokens, 0.01);
    }

    // ==== 3. 混合中英文估算 ====

    @Test
    void estimateTextTokens_mixedChineseEnglish() {
        // 混合文本：中英混合
        String mixed = "你好世界Hello world test";
        double tokens = L0TokenEstimatorV2.estimateTextTokens(mixed);
        double ratio = L0TokenEstimatorV2.detectChineseRatio(mixed);
        double tokensPerChar = (1.0 + ratio) / 4.0;
        double expected = mixed.length() * tokensPerChar;
        assertEquals(expected, tokens, 0.01);
    }

    // ==== 4. 代码块估算 ====

    @Test
    void estimateBlock_codeText_charsDiv3_5() {
        // 代码块（TEXT + tool标记）：chars/3.5
        String code = "function add(a, b) { return a + b; }";
        MessagePart part = MessagePart.builder()
                .type(MsgPartType.TEXT)
                .id("part_code").sessionID("sess_test")
                .messageID("msg_code").text(code).tool("code_search").build();
        double tokens = estimator.estimateBlock(part);
        assertEquals(code.length() / 3.5, tokens, 0.01);
    }

    @Test
    void estimateTokens_codeMessage_withSafetyFactor() {
        // 代码消息估算含安全系数
        String code = "function add(a, b) { return a + b; }"; // 35 chars
        ChatMessage msg = buildCodeTextMessage(code, "code_search");
        double rawTokens = 35 / 3.5; // 10.0
        int expected = (int) Math.ceil(rawTokens * L0TokenEstimatorV2.SAFETY_FACTOR);
        assertEquals(expected, estimator.estimateTokens(msg));
    }

    // ==== 5. 工具结果估算（带 padding） ====

    @Test
    void estimateToolResultTokens_charsDiv4_plusPadding() {
        // 工具结果：chars/4 + padding(200)
        String output = "File content here with some data";
        double tokens = L0TokenEstimatorV2.estimateToolResultTokens(output);
        double expected = output.length() / 4.0 + L0TokenEstimatorV2.TOOL_RESULT_PADDING;
        assertEquals(expected, tokens, 0.01);
    }

    @Test
    void estimateBlock_toolPart_charsDiv4_plusPadding() {
        // 工具块估算
        String output = "result: 42"; // 10 chars
        ChatMessage msg = buildToolMessage("read_file", output);
        double rawTokens = output.length() / 4.0 + L0TokenEstimatorV2.TOOL_RESULT_PADDING;
        int expected = (int) Math.ceil(rawTokens * L0TokenEstimatorV2.SAFETY_FACTOR);
        assertEquals(expected, estimator.estimateTokens(List.of(msg)));
    }

    @Test
    void estimateToolResultTokens_emptyOutput_returnsPadding() {
        // 空输出：仅有 padding
        assertEquals(L0TokenEstimatorV2.TOOL_RESULT_PADDING,
                L0TokenEstimatorV2.estimateToolResultTokens(""), 0.01);
        assertEquals(L0TokenEstimatorV2.TOOL_RESULT_PADDING,
                L0TokenEstimatorV2.estimateToolResultTokens(null), 0.01);
    }

    // ==== 6. Reasoning 块估算 ====

    @Test
    void estimateBlock_reasoning_charsDiv4() {
        // thinking 块：chars/4
        String reasoning = "Let me analyze this problem step by step";
        MessagePart part = MessagePart.builder()
                .type(MsgPartType.REASONING)
                .id("part_r").sessionID("sess_test")
                .messageID("msg_r").reasoning(reasoning).build();
        double tokens = estimator.estimateBlock(part);
        assertEquals(reasoning.length() / 4.0, tokens, 0.01);
    }

    @Test
    void estimateTokens_reasoningMessage_withSafetyFactor() {
        // thinking 消息含安全系数
        String reasoning = "Let me analyze this problem step by step"; // 41 chars
        ChatMessage msg = buildReasoningMessage(reasoning);
        double rawTokens = reasoning.length() / 4.0;
        int expected = (int) Math.ceil(rawTokens * L0TokenEstimatorV2.SAFETY_FACTOR);
        assertEquals(expected, estimator.estimateTokens(List.of(msg)));
    }

    // ==== 7. 多条消息累加估算 ====

    @Test
    void estimateTokens_mixedMessageTypes() {
        // 构建混合消息列表：1条文本 + 1条代码 + 1条工具结果
        String text = "你好世界Hello"; // 混合中英文文本
        String code = "function add(a, b) { return a + b; }"; // 代码文本，35 chars
        String toolOutput = "result: 42"; // 工具输出，10 chars

        ChatMessage textMsg = buildTextMessage(MsgPartType.TEXT, text);
        ChatMessage codeMsg = buildCodeTextMessage(code, "code_search");
        ChatMessage toolMsg = buildToolMessage("read_file", toolOutput);

        List<ChatMessage> messages = List.of(textMsg, codeMsg, toolMsg);
        int totalTokens = estimator.estimateTokens(messages);

        // 手动计算预期值
        double textRatio = L0TokenEstimatorV2.detectChineseRatio(text);
        double textTokens = text.length() * (1.0 + textRatio) / 4.0;
        double codeTokens = code.length() / 3.5; // 35/3.5 = 10
        double toolTokens = toolOutput.length() / 4.0 + L0TokenEstimatorV2.TOOL_RESULT_PADDING;
        double rawTotal = textTokens + codeTokens + toolTokens;
        int expected = (int) Math.ceil(rawTotal * L0TokenEstimatorV2.SAFETY_FACTOR);

        assertEquals(expected, totalTokens);
    }

    @Test
    void estimateTokens_singleMessage() {
        // 单条消息估算
        String text = "Hello world"; // 11 chars, ratio=0
        ChatMessage msg = buildTextMessage(MsgPartType.TEXT, text);
        double rawTokens = L0TokenEstimatorV2.estimateTextTokens(text);
        int expected = (int) Math.ceil(rawTokens * L0TokenEstimatorV2.SAFETY_FACTOR);
        assertEquals(expected, estimator.estimateTokens(msg));
    }

    // ==== 8. 空消息/空块边界情况 ====

    @Test
    void estimateTokens_emptyList_returnsZero() {
        assertEquals(0, L0TokenEstimatorV2.estimateTokens((List<ChatMessage>) null));
        assertEquals(0, L0TokenEstimatorV2.estimateTokens(List.of()));
    }

    @Test
    void estimateTokens_nullMessage_returnsZero() {
        assertEquals(0, estimator.estimateTokens((ChatMessage) null));
    }

    @Test
    void estimateTokens_emptyPartsMessage_returnsZero() {
        ChatMessage emptyMsg = buildEmptyMessage();
        assertEquals(0, estimator.estimateTokens(emptyMsg));
    }

    @Test
    void estimateBlock_nullPart_returnsZero() {
        assertEquals(0, estimator.estimateBlock(null), 0.01);
    }

    @Test
    void estimateBlock_nullType_returnsZero() {
        MessagePart part = MessagePart.builder()
                .id("p1").sessionID("s1").messageID("m1").build();
        // type 未设置，为 null
        assertEquals(0, estimator.estimateBlock(part), 0.01);
    }

    @Test
    void estimateBlock_emptyText_returnsZero() {
        MessagePart part = MessagePart.builder()
                .type(MsgPartType.TEXT)
                .id("p1").sessionID("s1").messageID("m1").text("").build();
        assertEquals(0, estimator.estimateBlock(part), 0.01);
    }

    @Test
    void estimateBlock_nullText_returnsZero() {
        MessagePart part = MessagePart.builder()
                .type(MsgPartType.TEXT)
                .id("p1").sessionID("s1").messageID("m1").build();
        // text 未设置，为 null
        assertEquals(0, estimator.estimateBlock(part), 0.01);
    }

    // ==== 9. 安全系数验证 ====

    @Test
    void safetyFactor_isFourThirds() {
        assertEquals(4.0 / 3.0, L0TokenEstimatorV2.SAFETY_FACTOR, 0.001);
    }

    @Test
    void safetyFactor_appliedInEstimateTokens() {
        // 单条纯英文消息，验证安全系数应用
        String text = "Hello world"; // 11 chars, ratio=0
        ChatMessage msg = buildTextMessage(MsgPartType.TEXT, text);

        double rawTokens = L0TokenEstimatorV2.estimateTextTokens(text);
        int estimated = estimator.estimateTokens(List.of(msg));
        int expected = (int) Math.ceil(rawTokens * L0TokenEstimatorV2.SAFETY_FACTOR);

        assertEquals(expected, estimated);
    }

    @Test
    void safetyFactor_appliedInSingleMessageEstimate() {
        // 单条消息估算也应用安全系数
        String text = "Hello world"; // 11 chars, ratio=0
        ChatMessage msg = buildTextMessage(MsgPartType.TEXT, text);

        double rawTokens = L0TokenEstimatorV2.estimateTextTokens(text);
        int estimated = estimator.estimateTokens(msg);
        int expected = (int) Math.ceil(rawTokens * L0TokenEstimatorV2.SAFETY_FACTOR);

        assertEquals(expected, estimated);
    }

    // ==== 10. 模型 token 限制查询 ====

    @Test
    void getModelTokenLimit_glm51_returns128000() {
        assertEquals(128000, L0TokenEstimatorV2.getModelTokenLimit("glm-5.1"));
    }

    @Test
    void getModelTokenLimit_claudeSonnet4_6_returns200000() {
        assertEquals(200000, L0TokenEstimatorV2.getModelTokenLimit("claude-sonnet-4-6"));
    }

    @Test
    void getModelTokenLimit_deepseekV4Pro_returns128000() {
        assertEquals(128000, L0TokenEstimatorV2.getModelTokenLimit("deepseek-v4-pro"));
    }

    @Test
    void getModelTokenLimit_qwen3_6Plus_returns128000() {
        assertEquals(128000, L0TokenEstimatorV2.getModelTokenLimit("qwen3.6-plus"));
    }

    @Test
    void getModelTokenLimit_gpt4o_returns128000() {
        assertEquals(128000, L0TokenEstimatorV2.getModelTokenLimit("gpt-4o"));
    }

    @Test
    void getModelTokenLimit_qwenMax_returns32000() {
        assertEquals(32000, L0TokenEstimatorV2.getModelTokenLimit("qwen-max"));
    }

    @Test
    void getModelTokenLimit_qwenPlus_returns128000() {
        assertEquals(128000, L0TokenEstimatorV2.getModelTokenLimit("qwen-plus"));
    }

    @Test
    void getModelTokenLimit_deepseekChat_returns64000() {
        assertEquals(64000, L0TokenEstimatorV2.getModelTokenLimit("deepseek-chat"));
    }

    @Test
    void getModelTokenLimit_unknownModel_returnsDefault128000() {
        assertEquals(128000, L0TokenEstimatorV2.getModelTokenLimit("unknown-model"));
    }

    @Test
    void getModelTokenLimit_null_returnsDefault128000() {
        assertEquals(128000, L0TokenEstimatorV2.getModelTokenLimit(null));
    }

    @Test
    void getModelTokenLimit_empty_returnsDefault128000() {
        assertEquals(128000, L0TokenEstimatorV2.getModelTokenLimit(""));
    }

    @Test
    void getModelTokenLimit_fuzzyMatch_withPrefix() {
        // 模糊匹配：modelId 包含已知模型名
        assertEquals(128000, L0TokenEstimatorV2.getModelTokenLimit("provider/glm-5.1"));
        assertEquals(200000, L0TokenEstimatorV2.getModelTokenLimit("anthropic/claude-sonnet-4-6"));
        assertEquals(128000, L0TokenEstimatorV2.getModelTokenLimit("deepseek-v4-pro-v2"));
    }

    @Test
    void getModelTokenLimit_fuzzyMatch_prefersLongestKey() {
        assertEquals(32000, L0TokenEstimatorV2.getModelTokenLimit("custom/qwen-max-v2"));
        assertEquals(128000, L0TokenEstimatorV2.getModelTokenLimit("custom/qwen-plus-turbo"));
    }

    @Test
    void estimateTokensNeutral_excludesSafetyFactor() {
        String text = "Hello world, this is a test message for token estimation.";
        ChatMessage msg = buildTextMessage(MsgPartType.TEXT, text);
        int withSafety = L0TokenEstimatorV2.estimateTokens(List.of(msg));
        int neutral = L0TokenEstimatorV2.estimateTokensNeutral(List.of(msg));
        assertTrue(neutral < withSafety, "中性估算应小于含安全系数的估算");
    }

    @Test
    void estimateCharsAsTokens_alignsWithL0ToolRatio() {
        int tokens = L0TokenEstimatorV2.estimateCharsAsTokens(4000);
        int expected = (int) Math.ceil((4000 / 4.0) * L0TokenEstimatorV2.SAFETY_FACTOR);
        assertEquals(expected, tokens);
    }

    // ==== 中文字符判断 ====

    @Test
    void isChineseChar_commonCharacters() {
        assertTrue(L0TokenEstimatorV2.isChineseChar('你'));
        assertTrue(L0TokenEstimatorV2.isChineseChar('好'));
        assertTrue(L0TokenEstimatorV2.isChineseChar('世'));
        assertTrue(L0TokenEstimatorV2.isChineseChar('界'));
    }

    @Test
    void isChineseChar_englishLetters_returnsFalse() {
        assertTrue(!L0TokenEstimatorV2.isChineseChar('H'));
        assertTrue(!L0TokenEstimatorV2.isChineseChar('a'));
        assertTrue(!L0TokenEstimatorV2.isChineseChar('0'));
    }

    // ==== detectChineseRatio ====

    @Test
    void detectChineseRatio_pureChinese_returnsOne() {
        assertEquals(1.0, L0TokenEstimatorV2.detectChineseRatio("你好世界"), 0.01);
    }

    @Test
    void detectChineseRatio_pureEnglish_returnsZero() {
        assertEquals(0.0, L0TokenEstimatorV2.detectChineseRatio("Hello world"), 0.01);
    }

    @Test
    void detectChineseRatio_emptyString_returnsZero() {
        assertEquals(0.0, L0TokenEstimatorV2.detectChineseRatio(""));
        assertEquals(0.0, L0TokenEstimatorV2.detectChineseRatio(null));
    }

    @Test
    void detectChineseRatio_whitespaceExcluded() {
        // 空白字符不计入统计
        String text = "你 好"; // 2个中文字符 + 1个空格，ratio=2/2=1.0
        assertEquals(1.0, L0TokenEstimatorV2.detectChineseRatio(text), 0.01);
    }

    // ==== 常量验证 ====

    @Test
    void imageTokens_is2000() {
        assertEquals(2000, L0TokenEstimatorV2.IMAGE_TOKENS);
    }

    @Test
    void toolResultPadding_is200() {
        assertEquals(200, L0TokenEstimatorV2.TOOL_RESULT_PADDING);
    }

    // ==== PATCH 类型按代码块估算 ====

    @Test
    void estimateBlock_patchType_codeRate() {
        String patchContent = "--- a/file.txt\n+++ b/file.txt\n@@ -1,3 +1,3 @@\n-old line\n+new line"; // 56 chars
        MessagePart part = MessagePart.builder()
                .type(MsgPartType.PATCH)
                .id("p_patch").sessionID("sess_test")
                .messageID("msg_patch").text(patchContent).build();
        double tokens = estimator.estimateBlock(part);
        assertEquals(patchContent.length() / 3.5, tokens, 0.01);
    }

    @Test
    void estimateTokens_patchMessage_withSafetyFactor() {
        String patchContent = "--- a/file.txt\n+++ b/file.txt\n@@ -1,3 +1,3 @@\n-old line\n+new line"; // 56 chars
        ChatMessage msg = buildTextMessage(MsgPartType.PATCH, patchContent);
        int tokens = estimator.estimateTokens(List.of(msg));

        double rawTokens = patchContent.length() / 3.5;
        int expected = (int) Math.ceil(rawTokens * L0TokenEstimatorV2.SAFETY_FACTOR);
        assertEquals(expected, tokens);
    }

    // ==== 构造函数测试 ====

    @Test
    void constructor_defaultConfig() {
        L0TokenEstimatorV2 est = new L0TokenEstimatorV2();
        // 默认构造也能正常估算
        String text = "Hello world"; // 11 chars
        ChatMessage msg = buildTextMessage(MsgPartType.TEXT, text);
        double rawTokens = L0TokenEstimatorV2.estimateTextTokens(text);
        int expected = (int) Math.ceil(rawTokens * L0TokenEstimatorV2.SAFETY_FACTOR);
        assertEquals(expected, est.estimateTokens(msg));
    }

    @Test
    void constructor_withNullConfig() {
        L0TokenEstimatorV2 est = new L0TokenEstimatorV2(null);
        // null 配置也能正常估算
        String text = "Hello world"; // 11 chars
        ChatMessage msg = buildTextMessage(MsgPartType.TEXT, text);
        double rawTokens = L0TokenEstimatorV2.estimateTextTokens(text);
        int expected = (int) Math.ceil(rawTokens * L0TokenEstimatorV2.SAFETY_FACTOR);
        assertEquals(expected, est.estimateTokens(msg));
    }

    // ==== STEP_START / STEP_FINISH 固定估算 ====

    @Test
    void estimateBlock_stepStart_fixed10() {
        MessagePart part = MessagePart.builder()
                .type(MsgPartType.STEP_START)
                .id("p_ss").sessionID("sess_test")
                .messageID("msg_ss").snapshot("snap_1").build();
        assertEquals(10, estimator.estimateBlock(part), 0.01);
    }

    @Test
    void estimateBlock_stepFinish_fixed10() {
        MessagePart part = MessagePart.builder()
                .type(MsgPartType.STEP_FINISH)
                .id("p_sf").sessionID("sess_test")
                .messageID("msg_sf").reason("done").build();
        assertEquals(10, estimator.estimateBlock(part), 0.01);
    }

    // ==== getTokenLimit 向后兼容别名 ====

    @Test
    void getTokenLimit_alias_delegatesToGetModelTokenLimit() {
        // getTokenLimit 是 getModelTokenLimit 的别名，结果一致
        assertEquals(L0TokenEstimatorV2.getModelTokenLimit("glm-5.1"),
                L0TokenEstimatorV2.getTokenLimit("glm-5.1"));
        assertEquals(L0TokenEstimatorV2.getModelTokenLimit("claude-sonnet-4-6"),
                L0TokenEstimatorV2.getTokenLimit("claude-sonnet-4-6"));
        assertEquals(L0TokenEstimatorV2.getModelTokenLimit(null),
                L0TokenEstimatorV2.getTokenLimit(null));
    }
}