package com.winning.ihs.agentrt.chat.compact;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.core.config.CompactionConfig;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import com.winning.ihs.agentrt.msg.part.ToolState;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * L4AutoCompactHandler 测试 — 覆盖自动摘要压缩的所有场景。
 */
class L4AutoCompactHandlerTest {

    private L4AutoCompactHandler handler;
    private CompactionConfig config;

    @BeforeEach
    void setUp() {
        handler = new L4AutoCompactHandler();
        config = new CompactionConfig();
        config.getAutoCompact().setUseLlmSummary(false);
    }

    // ==== 辅助方法 ====

    private ChatMessage buildTextMessage(MessageInfo.MessageType type, String text) {
        MessageInfo info = MessageInfo.infoBuilder()
                .type(type)
                .id("msg_" + System.nanoTime()).sessionId("sess_test")
                .createdAt(System.currentTimeMillis())
                .updatedAt(System.currentTimeMillis()).build();
        MessagePart part = MessagePart.builder()
                .type(MsgPartType.TEXT)
                .id("part_" + System.nanoTime()).sessionID("sess_test")
                .messageID("msg_" + System.nanoTime()).text(text).build();
        return new ChatMessage(info, new ArrayList<>(List.of(part)));
    }

    private ChatMessage buildToolMessage(String output) {
        MessageInfo info = MessageInfo.infoBuilder()
                .type(MessageInfo.MessageType.ASSISTANT)
                .id("msg_tool_" + System.nanoTime()).sessionId("sess_test")
                .createdAt(System.currentTimeMillis())
                .updatedAt(System.currentTimeMillis()).build();
        MessagePart toolPart = MessagePart.builder()
                .type(MsgPartType.TOOL)
                .id("part_tool_" + System.nanoTime()).sessionID("sess_test")
                .messageID("msg_tool_" + System.nanoTime())
                .tool("test_tool").callID("call_" + System.nanoTime()).build();
        ToolState state = ToolState.builder()
                .status(ToolState.ToolStatus.COMPLETED)
                .output(output).build();
        toolPart.setState(state);
        return new ChatMessage(info, List.of(toolPart));
    }

    private List<ChatMessage> buildMessageList(int count) {
        List<ChatMessage> messages = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            MessageInfo.MessageType type = (i % 2 == 0)
                    ? MessageInfo.MessageType.USER : MessageInfo.MessageType.ASSISTANT;
            messages.add(buildTextMessage(type, "消息内容编号" + i));
        }
        return messages;
    }

    // ==== 1. 边界输入 ====

    @Test
    void execute_nullMessages_returnsEmptyList() {
        List<ChatMessage> result = handler.execute(null, config, "sess_test");
        assertNotNull(result);
        assertTrue(result.isEmpty());
    }

    @Test
    void execute_emptyMessages_returnsEmptyList() {
        List<ChatMessage> result = handler.execute(new ArrayList<>(), config, "sess_test");
        assertNotNull(result);
        assertTrue(result.isEmpty());
    }

    @Test
    void execute_smallMessageList_shrinksTailAndStillSummarizes() {
        // 走到 L4 必已超限：10条 ≤ tailProtection(20) → 尾保缩小为 10/2=5 继续摘要
        // summaryEnd = ceil(10*0.7)=7 > tailStart(10-5=5) → 调整为5
        // 结果 = 1条摘要 + 5条尾部 = 6条
        List<ChatMessage> messages = buildMessageList(10);
        List<ChatMessage> result = handler.execute(messages, config, "sess_test");
        assertEquals(6, result.size());
        // 首条为摘要消息
        boolean hasCompact = result.get(0).getParts().stream()
                .anyMatch(p -> p.getType() == MsgPartType.COMPACT);
        assertTrue(hasCompact, "少消息场景也应生成摘要，避免击穿 L5");
        // 尾部 5 条与原始一致
        for (int i = 0; i < 5; i++) {
            assertEquals(messages.get(5 + i), result.get(1 + i));
        }
    }

    @Test
    void execute_exactlyTailProtectionSize_shrinksTailAndSummarizes() {
        // 恰好20条 = tailProtection → 尾保缩小为 10 继续摘要
        // summaryEnd = ceil(20*0.7)=14 > tailStart(20-10=10) → 调整为10
        // 结果 = 1条摘要 + 10条尾部 = 11条
        List<ChatMessage> messages = buildMessageList(20);
        List<ChatMessage> result = handler.execute(messages, config, "sess_test");
        assertEquals(11, result.size());
    }

    // ==== 2. 正常摘要压缩 ====

    @Test
    void execute_normalCompression_createsSummaryAndTail() {
        // 50条消息, summaryRatio=0.7, tailProtection=20
        // summaryEndIndex = ceil(50*0.7) = 35
        // tailStartIndex = 50-20 = 30
        // summaryEndIndex(35) > tailStartIndex(30) → 调整为30
        List<ChatMessage> messages = buildMessageList(50);
        List<ChatMessage> result = handler.execute(messages, config, "sess_test");

        // 结果 = 1条摘要 + 20条尾部 = 21条
        assertEquals(21, result.size());

        // 首条是摘要消息
        ChatMessage summaryMsg = result.get(0);
        boolean hasCompact = false;
        for (MessagePart part : summaryMsg.getParts()) {
            if (part.getType() == MsgPartType.COMPACT) {
                hasCompact = true;
                assertTrue(part.getText().contains("[compact summary]"));
                assertTrue(part.getSynthetic());
            }
        }
        assertTrue(hasCompact, "首条消息应包含 COMPACT 类型 part");
    }

    @Test
    void execute_tailMessagesPreserved() {
        List<ChatMessage> messages = buildMessageList(50);
        List<ChatMessage> result = handler.execute(messages, config, "sess_test");

        // 尾部20条应与原始尾部一致
        int tailProtection = config.getAutoCompact().getTailProtection();
        int tailStartInOriginal = messages.size() - tailProtection;

        // result[1]..result[20] 应对应 original[30]..original[49]
        for (int i = 0; i < tailProtection; i++) {
            assertEquals(messages.get(tailStartInOriginal + i), result.get(1 + i));
        }
    }

    @Test
    void execute_summaryContainsUserAndAssistantLabels() {
        List<ChatMessage> messages = new ArrayList<>();
        messages.add(buildTextMessage(MessageInfo.MessageType.USER, "用户提问"));
        messages.add(buildTextMessage(MessageInfo.MessageType.ASSISTANT, "助手回答"));
        // 补到30条（超过tailProtection=20）
        for (int i = 2; i < 30; i++) {
            messages.add(buildTextMessage(MessageInfo.MessageType.USER, "补充" + i));
        }

        List<ChatMessage> result = handler.execute(messages, config, "sess_test");

        // 检查摘要内容包含标签
        ChatMessage summaryMsg = result.get(0);
        String summaryText = extractText(summaryMsg);
        assertTrue(summaryText.contains("[用户]"), "摘要应包含用户标签");
        assertTrue(summaryText.contains("[助手]"), "摘要应包含助手标签");
    }

    // ==== 3. 消息类型标签 ====

    @Test
    void execute_systemMessage_hasSystemLabel() {
        List<ChatMessage> messages = new ArrayList<>();
        messages.add(buildTextMessage(MessageInfo.MessageType.SYSTEM, "系统提示"));
        for (int i = 1; i < 25; i++) {
            messages.add(buildTextMessage(MessageInfo.MessageType.USER, "消息" + i));
        }

        List<ChatMessage> result = handler.execute(messages, config, "sess_test");
        String summaryText = extractText(result.get(0));
        assertTrue(summaryText.contains("[系统]"), "摘要应包含系统标签");
    }

    // ==== 4. 工具输出截断 ====

    @Test
    void execute_toolOutputTruncated_whenOver200Chars() {
        List<ChatMessage> messages = new ArrayList<>();
        messages.add(buildToolMessage("A".repeat(500)));
        for (int i = 1; i < 25; i++) {
            messages.add(buildTextMessage(MessageInfo.MessageType.USER, "补充消息" + i));
        }

        List<ChatMessage> result = handler.execute(messages, config, "sess_test");
        String summaryText = extractText(result.get(0));
        assertTrue(summaryText.contains("...[truncated]"),
                "超200字符的工具输出应在摘要中被截断");
    }

    @Test
    void execute_toolOutputPreserved_whenUnder200Chars() {
        List<ChatMessage> messages = new ArrayList<>();
        messages.add(buildToolMessage("短结果"));
        for (int i = 1; i < 25; i++) {
            messages.add(buildTextMessage(MessageInfo.MessageType.USER, "补充消息" + i));
        }

        List<ChatMessage> result = handler.execute(messages, config, "sess_test");
        String summaryText = extractText(result.get(0));
        assertTrue(summaryText.contains("短结果"));
        assertFalse(summaryText.contains("...[truncated]"));
    }

    // ==== 5. 自定义配置 ====

    @Test
    void execute_customSummaryRatio_adjustsSplitPoint() {
        // summaryRatio=0.5, 40条消息
        // summaryEndIndex = ceil(40*0.5) = 20
        // tailStartIndex = 40-20 = 20
        // summaryEndIndex(20) == tailStartIndex(20) → 不调整
        CompactionConfig customConfig = new CompactionConfig();
        customConfig.getAutoCompact().setSummaryRatio(0.5);

        List<ChatMessage> messages = buildMessageList(40);
        List<ChatMessage> result = handler.execute(messages, customConfig, "sess_test");

        // 结果 = 1条摘要 + 20条尾部 = 21条
        assertEquals(21, result.size());
    }

    @Test
    void execute_customTailProtection_adjustsTailCount() {
        // tailProtection=5, 30条消息
        CompactionConfig customConfig = new CompactionConfig();
        customConfig.getAutoCompact().setTailProtection(5);

        List<ChatMessage> messages = buildMessageList(30);
        List<ChatMessage> result = handler.execute(messages, customConfig, "sess_test");

        // 结果 = 1条摘要 + 5条尾部 = 6条
        assertEquals(6, result.size());
    }

    // ==== 6. 熔断器交互 ====

    @Test
    void execute_withCircuitBreaker_recordsSuccess() {
        L4CompactionCircuitBreaker cb = new L4CompactionCircuitBreaker(3);
        L4AutoCompactHandler handlerWithCb = new L4AutoCompactHandler(cb);

        List<ChatMessage> messages = buildMessageList(50);
        List<ChatMessage> result = handlerWithCb.execute(messages, config, "sess_test");

        // 执行成功后，熔断器应记录成功（重置连续失败计数）
        assertEquals(L4CompactionCircuitBreaker.CircuitState.CLOSED, cb.getState());
        assertEquals(21, result.size());
    }

    @Test
    void execute_noCircuitBreaker_worksNormally() {
        L4AutoCompactHandler handlerNoCb = new L4AutoCompactHandler(null);
        List<ChatMessage> messages = buildMessageList(50);
        List<ChatMessage> result = handlerNoCb.execute(messages, config, "sess_test");
        assertEquals(21, result.size());
    }

    @Test
    void execute_llmSummaryUsedWhenEnabled() {
        L4LlmSummarizer mockSummarizer = new L4LlmSummarizer(messages -> "LLM 生成的摘要内容");
        L4AutoCompactHandler llmHandler = new L4AutoCompactHandler(null, mockSummarizer);
        CompactionConfig llmConfig = new CompactionConfig();
        llmConfig.getAutoCompact().setUseLlmSummary(true);

        List<ChatMessage> messages = buildMessageList(50);
        List<ChatMessage> result = llmHandler.execute(messages, llmConfig, "sess_test");

        assertEquals(21, result.size());
        String summaryText = extractText(result.get(0));
        assertEquals("LLM 生成的摘要内容", summaryText);
    }

    @Test
    void execute_llmFailureFallsBackToRuleBased() {
        L4LlmSummarizer failingSummarizer = new L4LlmSummarizer(messages -> {
            throw new RuntimeException("LLM unavailable");
        });
        L4AutoCompactHandler llmHandler = new L4AutoCompactHandler(null, failingSummarizer);
        CompactionConfig llmConfig = new CompactionConfig();
        llmConfig.getAutoCompact().setUseLlmSummary(true);

        List<ChatMessage> messages = buildMessageList(50);
        List<ChatMessage> result = llmHandler.execute(messages, llmConfig, "sess_test");

        String summaryText = extractText(result.get(0));
        assertTrue(summaryText.contains("[compact summary]"), "LLM 失败应降级规则摘要");
    }

    // ==== 7. summaryEndIndex 调整逻辑 ====

    @Test
    void execute_summaryOverlapTail_adjustsSummaryEndIndex() {
        // 25条消息, summaryRatio=0.9, tailProtection=20
        // summaryEndIndex = ceil(25*0.9) = 23
        // tailStartIndex = 25-20 = 5
        // summaryEndIndex(23) > tailStartIndex(5) → 调整为5
        CompactionConfig customConfig = new CompactionConfig();
        customConfig.getAutoCompact().setSummaryRatio(0.9);

        List<ChatMessage> messages = buildMessageList(25);
        List<ChatMessage> result = handler.execute(messages, customConfig, "sess_test");

        // 结果 = 1条摘要(只摘要前5条) + 20条尾部 = 21条
        assertEquals(21, result.size());
    }

    @Test
    void execute_summaryEndIndexZero_returnsOriginal() {
        // summaryRatio极小, summaryEndIndex=0 → 返回原列表
        CompactionConfig customConfig = new CompactionConfig();
        customConfig.getAutoCompact().setSummaryRatio(0.01);

        List<ChatMessage> messages = buildMessageList(30);
        List<ChatMessage> result = handler.execute(messages, customConfig, "sess_test");

        // summaryEndIndex = ceil(30*0.01) = 1, tailStartIndex = 30-20 = 10
        // summaryEndIndex(1) < tailStartIndex(10), 所以正常执行
        // 但摘要内容极少，只有1条消息被摘要
        assertEquals(21, result.size());
    }

    // ==== 辅助方法 ====

    private String extractText(ChatMessage msg) {
        if (msg == null || msg.getParts() == null) return "";
        StringBuilder sb = new StringBuilder();
        for (MessagePart part : msg.getParts()) {
            if (part.getText() != null) sb.append(part.getText());
        }
        return sb.toString();
    }
}