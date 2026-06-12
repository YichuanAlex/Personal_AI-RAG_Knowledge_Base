package com.winning.ihs.agentrt.chat.compact;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.core.config.CompactionConfig;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import com.winning.ihs.agentrt.msg.part.ToolState;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * L3MicroCompact (L3 微压缩) 单元测试。
 * 适配新版 L3MicroCompact.compact(messages, currentTokenCount, modelTokenLimit) 签名。
 */
class L3MicroCompactTest {

    private CompactionConfig.MicroConfig microConfig;

    @BeforeEach
    void setUp() {
        microConfig = new CompactionConfig.MicroConfig();
        // 默认: gapThresholdMinutes=60, compactableThreshold=10, keepCompactable=5
    }

    // ===== 辅助方法 =====

    private ChatMessage buildAssistantMsgWithTool(String id, String toolName,
                                                    String toolOutput, long createdAtMs) {
        MessageInfo info = MessageInfo.builder()
                .type(MessageInfo.MessageType.ASSISTANT)
                .id(id).sessionId("test-session")
                .createdAt(createdAtMs).updatedAt(createdAtMs).build();

        List<MessagePart> parts = new ArrayList<>();
        parts.add(MessagePart.builder()
                .type(MsgPartType.TEXT).id("p-text-" + id).sessionID("test-session")
                .messageID(id).text("some text").build());
        parts.add(MessagePart.builder()
                .type(MsgPartType.TOOL).id("p-tool-" + id).sessionID("test-session")
                .messageID(id).callID("call-" + id).tool(toolName)
                .state(ToolState.builder()
                        .status(ToolState.ToolStatus.COMPLETED)
                        .input(java.util.Map.of()).output(toolOutput)
                        .startTime(createdAtMs).endTime(createdAtMs + 1000)
                        .build())
                .build());
        return new ChatMessage(info, parts);
    }

    private ChatMessage buildAssistantMsg(String id, long createdAtMs) {
        MessageInfo info = MessageInfo.builder()
                .type(MessageInfo.MessageType.ASSISTANT)
                .id(id).sessionId("test-session")
                .createdAt(createdAtMs).updatedAt(createdAtMs).build();
        List<MessagePart> parts = new ArrayList<>();
        parts.add(MessagePart.builder()
                .type(MsgPartType.TEXT).id("p-text-" + id).sessionID("test-session")
                .messageID(id).text("just text").build());
        return new ChatMessage(info, parts);
    }

    private ChatMessage buildUserMsg(String id, long createdAtMs) {
        MessageInfo info = MessageInfo.builder()
                .type(MessageInfo.MessageType.USER)
                .id(id).sessionId("test-session")
                .createdAt(createdAtMs).updatedAt(createdAtMs).build();
        List<MessagePart> parts = new ArrayList<>();
        parts.add(MessagePart.builder()
                .type(MsgPartType.TEXT).id("p-text-" + id).sessionID("test-session")
                .messageID(id).text("user text").build());
        return new ChatMessage(info, parts);
    }

    private String repeat(String ch, int count) {
        return ch.repeat(count);
    }

    // ===== 基本场景 =====

    @Nested
    @DisplayName("基本场景")
    class BasicTests {

        @Test
        @DisplayName("空消息列表返回空结果")
        void emptyMessages() {
            L3MicroCompact mc = new L3MicroCompact(microConfig);
            L3MicroCompactResult result = mc.compact(List.of(), 1000, 5000);
            assertEquals(0, result.getTokensSaved());
            assertEquals(0, result.getFoldedCount());
            assertFalse(result.shouldProceedToL4());
        }

        @Test
        @DisplayName("null 消息列表返回 null 结果")
        void nullMessages() {
            L3MicroCompact mc = new L3MicroCompact(microConfig);
            L3MicroCompactResult result = mc.compact(null, 1000, 5000);
            assertNull(result.getMessages());
            assertEquals(0, result.getTokensSaved());
        }

        @Test
        @DisplayName("不满足触发条件时不压缩")
        void noTrigger() {
            // compactable数量 < threshold(5)，时间间隔不够
            List<ChatMessage> messages = new ArrayList<>();
            long baseTime = System.currentTimeMillis() - 10 * 60_000L;
            messages.add(buildUserMsg("u0", baseTime));
            messages.add(buildAssistantMsgWithTool("a0", "search",
                    repeat("X", 200), baseTime + 60_000L));
            messages.add(buildAssistantMsgWithTool("a1", "search",
                    repeat("X", 200), baseTime + 2 * 60_000L));
            // 只有2个compactable < threshold(5)

            L3MicroCompact mc = new L3MicroCompact(microConfig);
            L3MicroCompactResult result = mc.compact(messages, 1000, 5000);

            assertEquals(0, result.getFoldedCount());
            assertEquals(0, result.getTokensSaved());
        }
    }

    // ===== 计数触发 =====

    @Nested
    @DisplayName("计数触发")
    class CountTriggerTests {

        @Test
        @DisplayName("compactable数量≥threshold时触发折叠")
        void countTriggerFoldsOldToolResults() {
            // compactableThreshold=10, keepCompactable=5
            // 创建12条assistant，每条1个compactable → 12个compactable
            // 触发后保留最近5条，折叠前7条
            List<ChatMessage> messages = new ArrayList<>();
            long baseTime = System.currentTimeMillis() - 30 * 60_000L;
            messages.add(buildUserMsg("u0", baseTime));

            for (int i = 0; i < 12; i++) {
                // 间隔短（不触发时间条件），只触发计数条件
                messages.add(buildAssistantMsgWithTool("a" + i, "search",
                        repeat("X", 500), baseTime + i * 60_000L));
            }

            L3MicroCompact mc = new L3MicroCompact(microConfig);
            L3MicroCompactResult result = mc.compact(messages, 1000, 5000);

            // 折叠7条（12-5=7）
            assertTrue(result.getFoldedCount() >= 7);
            assertTrue(result.getTokensSaved() > 0);

            // 检查是否有摘要格式的工具结果
            boolean hasSummary = false;
            for (ChatMessage msg : result.getMessages()) {
                for (MessagePart part : msg.getParts()) {
                    if (part.getType() == MsgPartType.TOOL && part.getState() != null
                            && part.getState().getOutput() != null) {
                        if (part.getState().getOutput().contains("完成:")) {
                            hasSummary = true;
                        }
                    }
                }
            }
            assertTrue(hasSummary, "折叠后应包含摘要格式的工具结果");
        }

        @Test
        @DisplayName("compactable数量≤keepCompactable时不折叠")
        void noFoldWhenCompactableWithinKeepLimit() {
            // compactableThreshold=10, keepCompactable=5
            // 10个compactable 触发，但 ≤ keepCompactable(5) 时不折叠（需恰好等于 keep 边界）
            microConfig.setCompactableThreshold(10);
            microConfig.setKeepCompactable(10);
            List<ChatMessage> messages = new ArrayList<>();
            long baseTime = System.currentTimeMillis() - 30 * 60_000L;
            messages.add(buildUserMsg("u0", baseTime));

            for (int i = 0; i < 10; i++) {
                messages.add(buildAssistantMsgWithTool("a" + i, "search",
                        repeat("X", 200), baseTime + i * 60_000L));
            }

            L3MicroCompact mc = new L3MicroCompact(microConfig);
            L3MicroCompactResult result = mc.compact(messages, 1000, 5000);

            assertEquals(0, result.getFoldedCount());
        }
    }

    // ===== 时间触发 =====

    @Nested
    @DisplayName("时间触发")
    class TimeTriggerTests {

        @Test
        @DisplayName("最后两条assistant间隔≥gapThresholdMinutes时触发时间条件")
        void timeTriggerWithLargeGap() {
            microConfig.setGapThresholdMinutes(10);
            microConfig.setCompactableThreshold(100); // 计数条件设高，只靠时间触发

            long now = System.currentTimeMillis();
            long oldTime = now - 60 * 60_000L;
            long recentTime = now - 1 * 60_000L;

            List<ChatMessage> messages = new ArrayList<>();
            messages.add(buildUserMsg("u0", oldTime));
            // 两条assistant间隔=59分钟 > 10分钟
            messages.add(buildAssistantMsgWithTool("a0", "search",
                    repeat("X", 500), oldTime + 60_000L));
            messages.add(buildAssistantMsgWithTool("a1", "search",
                    repeat("X", 500), recentTime));

            L3MicroCompact mc = new L3MicroCompact(microConfig);
            L3MicroCompactResult result = mc.compact(messages, 1000, 5000);

            // 时间触发但只有2个compactable ≤ keepCompactable(5)，不实际折叠
            assertEquals(0, result.getFoldedCount());
        }

        @Test
        @DisplayName("时间间隔不足时不触发时间条件")
        void noTimeTriggerWithSmallGap() {
            microConfig.setGapThresholdMinutes(60);
            microConfig.setCompactableThreshold(100);

            long baseTime = System.currentTimeMillis() - 5 * 60_000L;
            List<ChatMessage> messages = new ArrayList<>();
            messages.add(buildUserMsg("u0", baseTime));
            messages.add(buildAssistantMsgWithTool("a0", "search",
                    repeat("X", 200), baseTime + 60_000L));
            messages.add(buildAssistantMsgWithTool("a1", "search",
                    repeat("X", 200), baseTime + 2 * 60_000L));

            L3MicroCompact mc = new L3MicroCompact(microConfig);
            L3MicroCompactResult result = mc.compact(messages, 1000, 5000);

            assertEquals(0, result.getFoldedCount());
            assertEquals(0, result.getTokensSaved());
        }
    }

    // ===== 摘要格式 =====

    @Nested
    @DisplayName("摘要格式")
    class SummaryFormatTests {

        @Test
        @DisplayName("折叠后的摘要格式为 [工具名 完成: 前100字摘要...]")
        void summaryFormat() {
            microConfig.setCompactableThreshold(3);
            microConfig.setKeepCompactable(2);

            List<ChatMessage> messages = new ArrayList<>();
            long baseTime = System.currentTimeMillis() - 30 * 60_000L;
            messages.add(buildUserMsg("u0", baseTime));

            for (int i = 0; i < 5; i++) {
                messages.add(buildAssistantMsgWithTool("a" + i, "search_" + i,
                        repeat("X", 500), baseTime + i * 60_000L));
            }

            L3MicroCompact mc = new L3MicroCompact(microConfig);
            L3MicroCompactResult result = mc.compact(messages, 1000, 5000);

            assertTrue(result.getFoldedCount() >= 3);

            for (ChatMessage msg : result.getMessages()) {
                for (MessagePart part : msg.getParts()) {
                    if (part.getType() == MsgPartType.TOOL && part.getState() != null) {
                        String output = part.getState().getOutput();
                        if (output.startsWith("[") && output.contains("完成:")) {
                            assertTrue(output.startsWith("[search_"));
                            assertTrue(output.contains(" 完成: "));
                            assertTrue(output.endsWith("...]"));
                            String content = output.substring(
                                    output.indexOf(" 完成: ") + 6,
                                    output.lastIndexOf("...]"));
                            assertTrue(content.length() <= 100);
                        }
                    }
                }
            }
        }

        @Test
        @DisplayName("短输出(≤100字)摘要保留全部内容")
        void shortOutputSummaryKeepsAll() {
            microConfig.setCompactableThreshold(3);
            microConfig.setKeepCompactable(2);

            List<ChatMessage> messages = new ArrayList<>();
            long baseTime = System.currentTimeMillis() - 30 * 60_000L;
            messages.add(buildUserMsg("u0", baseTime));

            for (int i = 0; i < 5; i++) {
                messages.add(buildAssistantMsgWithTool("a" + i, "short_tool",
                        repeat("Y", 50), baseTime + i * 60_000L));
            }

            L3MicroCompact mc = new L3MicroCompact(microConfig);
            L3MicroCompactResult result = mc.compact(messages, 1000, 5000);

            for (ChatMessage msg : result.getMessages()) {
                for (MessagePart part : msg.getParts()) {
                    if (part.getType() == MsgPartType.TOOL && part.getState() != null) {
                        String output = part.getState().getOutput();
                        if (output.startsWith("[") && output.contains("完成:")) {
                            assertTrue(output.contains(repeat("Y", 50)));
                        }
                    }
                }
            }
        }
    }

    // ===== shouldProceedToL4 =====

    @Nested
    @DisplayName("shouldProceedToL4")
    class ProceedToL4Tests {

        @Test
        @DisplayName("折叠后仍超限时 shouldProceedToL4=true")
        void proceedWhenOverLimit() {
            microConfig.setCompactableThreshold(3);
            microConfig.setKeepCompactable(2);

            List<ChatMessage> messages = new ArrayList<>();
            long baseTime = System.currentTimeMillis() - 30 * 60_000L;
            messages.add(buildUserMsg("u0", baseTime));
            for (int i = 0; i < 5; i++) {
                messages.add(buildAssistantMsgWithTool("a" + i, "search",
                        repeat("X", 500), baseTime + i * 60_000L));
            }

            L3MicroCompact mc = new L3MicroCompact(microConfig);
            L3MicroCompactResult result = mc.compact(messages, 10000, 5000);
            assertTrue(result.shouldProceedToL4());
        }

        @Test
        @DisplayName("折叠后不超限时 shouldProceedToL4=false")
        void noProceedWhenUnderLimit() {
            microConfig.setCompactableThreshold(3);
            microConfig.setKeepCompactable(2);

            List<ChatMessage> messages = new ArrayList<>();
            long baseTime = System.currentTimeMillis() - 30 * 60_000L;
            messages.add(buildUserMsg("u0", baseTime));
            for (int i = 0; i < 5; i++) {
                messages.add(buildAssistantMsgWithTool("a" + i, "search",
                        repeat("X", 500), baseTime + i * 60_000L));
            }

            L3MicroCompact mc = new L3MicroCompact(microConfig);
            L3MicroCompactResult result = mc.compact(messages, 100, 5000);
            assertFalse(result.shouldProceedToL4());
        }
    }

    // ===== 非COMPLETED工具不折叠 =====

    @Nested
    @DisplayName("非COMPLETED工具不折叠")
    class NonCompletedToolTests {

        @Test
        @DisplayName("PENDING/ERROR 状态工具不算compactable")
        void pendingErrorNotCompactable() {
            long baseTime = System.currentTimeMillis() - 30 * 60_000L;

            MessageInfo info = MessageInfo.builder()
                    .type(MessageInfo.MessageType.ASSISTANT)
                    .id("msg-mixed").sessionId("test-session")
                    .createdAt(baseTime).updatedAt(baseTime).build();

            List<MessagePart> parts = new ArrayList<>();
            parts.add(MessagePart.builder().type(MsgPartType.TEXT).id("p1").sessionID("test-session")
                    .messageID("msg-mixed").text("text").build());
            parts.add(MessagePart.builder().type(MsgPartType.TOOL).id("p2").sessionID("test-session")
                    .messageID("msg-mixed").callID("c1").tool("pending_tool")
                    .state(ToolState.builder().status(ToolState.ToolStatus.PENDING)
                            .input(java.util.Map.of()).raw("").build()).build());
            parts.add(MessagePart.builder().type(MsgPartType.TOOL).id("p3").sessionID("test-session")
                    .messageID("msg-mixed").callID("c2").tool("error_tool")
                    .state(ToolState.builder().status(ToolState.ToolStatus.ERROR)
                            .input(java.util.Map.of()).error("some error").build()).build());

            ChatMessage msg = new ChatMessage(info, parts);

            List<ChatMessage> messages = new ArrayList<>();
            messages.add(buildUserMsg("u0", baseTime));
            messages.add(msg);

            L3MicroCompact mc = new L3MicroCompact(microConfig);
            L3MicroCompactResult result = mc.compact(messages, 1000, 5000);

            assertEquals(0, result.getFoldedCount());
            ChatMessage compacted = result.getMessages().get(1);
            assertEquals(3, compacted.getParts().size());
        }

        @Test
        @DisplayName("空output的COMPLETED工具不compactable")
        void emptyOutputNotCompactable() {
            long baseTime = System.currentTimeMillis() - 30 * 60_000L;

            MessageInfo info = MessageInfo.builder()
                    .type(MessageInfo.MessageType.ASSISTANT)
                    .id("msg-empty").sessionId("test-session")
                    .createdAt(baseTime).updatedAt(baseTime).build();

            List<MessagePart> parts = new ArrayList<>();
            parts.add(MessagePart.builder().type(MsgPartType.TEXT).id("p1").sessionID("test-session")
                    .messageID("msg-empty").text("text").build());
            parts.add(MessagePart.builder().type(MsgPartType.TOOL).id("p2").sessionID("test-session")
                    .messageID("msg-empty").callID("c1").tool("empty_tool")
                    .state(ToolState.builder().status(ToolState.ToolStatus.COMPLETED)
                            .input(java.util.Map.of()).output("").build()).build());

            ChatMessage msg = new ChatMessage(info, parts);

            List<ChatMessage> messages = new ArrayList<>();
            messages.add(buildUserMsg("u0", baseTime));
            messages.add(msg);

            L3MicroCompact mc = new L3MicroCompact(microConfig);
            L3MicroCompactResult result = mc.compact(messages, 1000, 5000);

            assertEquals(0, result.getFoldedCount());
        }
    }

    // ===== 不修改原始列表 =====

    @Test
    @DisplayName("compact 不修改原始消息列表")
    void doesNotModifyOriginalList() {
        microConfig.setCompactableThreshold(3);
        microConfig.setKeepCompactable(2);

        List<ChatMessage> messages = new ArrayList<>();
        long baseTime = System.currentTimeMillis() - 30 * 60_000L;
        messages.add(buildUserMsg("u0", baseTime));
        for (int i = 0; i < 5; i++) {
            messages.add(buildAssistantMsgWithTool("a" + i, "search",
                    repeat("X", 500), baseTime + i * 60_000L));
        }

        String originalOutput = messages.get(1).getParts().stream()
                .filter(p -> p.getType() == MsgPartType.TOOL)
                .findFirst().orElseThrow().getState().getOutput();

        L3MicroCompact mc = new L3MicroCompact(microConfig);
        mc.compact(messages, 1000, 5000);

        assertEquals(originalOutput, messages.get(1).getParts().stream()
                .filter(p -> p.getType() == MsgPartType.TOOL)
                .findFirst().orElseThrow().getState().getOutput());
    }
}