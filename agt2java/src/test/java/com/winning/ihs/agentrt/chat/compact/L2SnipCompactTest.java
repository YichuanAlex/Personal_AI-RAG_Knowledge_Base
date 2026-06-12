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
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * L2SnipCompact (L2 逐条截断) 单元测试。
 * 适配新版 L2SnipCompact.compact(messages, currentTokenCount, modelTokenLimit) 签名。
 */
class L2SnipCompactTest {

    private CompactionConfig.SnipConfig snipConfig;
    private Set<String> protectedTools;

    /** 时间戳：距今超过 cacheTtl (5min) */
    private static final long OLD_TIME = System.currentTimeMillis() - 10 * 60_000L;
    /** 时间戳：距今在 cacheTtl (5min) 内 */
    private static final long RECENT_TIME = System.currentTimeMillis() - 2 * 60_000L;

    @BeforeEach
    void setUp() {
        snipConfig = new CompactionConfig.SnipConfig();
        protectedTools = Set.of("skill");
    }

    // ===== 辅助方法 =====

    private ChatMessage buildAssistantMsg(String id, String text, String toolName,
                                            String toolOutput, long createdAtMs) {
        MessageInfo info = MessageInfo.builder()
                .type(MessageInfo.MessageType.ASSISTANT)
                .id(id).sessionId("test-session")
                .createdAt(createdAtMs).updatedAt(createdAtMs).build();

        List<MessagePart> parts = new ArrayList<>();
        if (text != null && !text.isEmpty()) {
            parts.add(MessagePart.builder()
                    .type(MsgPartType.TEXT).id("p-text-" + id).sessionID("test-session")
                    .messageID(id).text(text).build());
        }
        if (toolName != null && toolOutput != null) {
            parts.add(MessagePart.builder()
                    .type(MsgPartType.TOOL).id("p-tool-" + id).sessionID("test-session")
                    .messageID(id).callID("call-" + id).tool(toolName)
                    .state(ToolState.builder()
                            .status(ToolState.ToolStatus.COMPLETED)
                            .input(java.util.Map.of()).output(toolOutput)
                            .startTime(createdAtMs).endTime(createdAtMs + 1000)
                            .build())
                    .build());
        }
        return new ChatMessage(info, parts);
    }

    private ChatMessage buildAssistantMsgOnlyText(String id, String text, long createdAtMs) {
        return buildAssistantMsg(id, text, null, null, createdAtMs);
    }

    private ChatMessage buildUserMsg(String id, String text, long createdAtMs) {
        MessageInfo info = MessageInfo.builder()
                .type(MessageInfo.MessageType.USER)
                .id(id).sessionId("test-session")
                .createdAt(createdAtMs).updatedAt(createdAtMs).build();
        List<MessagePart> parts = new ArrayList<>();
        parts.add(MessagePart.builder()
                .type(MsgPartType.TEXT).id("p-text-" + id).sessionID("test-session")
                .messageID(id).text(text).build());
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
            L2SnipCompact snip = new L2SnipCompact(snipConfig, protectedTools);
            L2SnipCompact.L2SnipResult result = snip.compact(List.of(), 1000, 5000);
            assertEquals(0, result.getSnippedCount());
            assertEquals(0, result.getTokensSaved());
            assertFalse(result.shouldProceedToL3());
        }

        @Test
        @DisplayName("null 消息列表返回 null 结果")
        void nullMessages() {
            L2SnipCompact snip = new L2SnipCompact(snipConfig, protectedTools);
            L2SnipCompact.L2SnipResult result = snip.compact(null, 1000, 5000);
            assertNull(result.getCompactedMessages());
            assertEquals(0, result.getTokensSaved());
        }

        @Test
        @DisplayName("所有消息都在保护范围，不裁剪")
        void allMessagesProtected() {
            // 只有3条assistant消息，全部在protectedRecent范围内
            List<ChatMessage> messages = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                messages.add(buildAssistantMsg("msg-" + i,
                        repeat("A", 100), "search", repeat("B", 400), OLD_TIME));
            }
            // 占比400/500=80%，但因protectedRecent=3全被保护
            snipConfig.setCacheTtlMinutes(1); // 消息都在TTL外

            L2SnipCompact snip = new L2SnipCompact(snipConfig, protectedTools);
            L2SnipCompact.L2SnipResult result = snip.compact(messages, 1000, 5000);

            assertEquals(0, result.getSnippedCount());
            assertEquals(3, result.getCompactedMessages().size());
        }
    }

    // ===== 硬清除测试 =====

    @Nested
    @DisplayName("硬清除 (≥50%)")
    class HardTrimTests {

        @Test
        @DisplayName("占比≥50%时硬清除，工具结果替换为头部片段+清除标记")
        void hardTrimKeepsHeadAndMarker() {
            // 文本100字符，工具输出300字符 → 300/400=75%≥50%
            String text = repeat("A", 100);
            String toolOutput = repeat("B", 300);
            snipConfig.setHardTrimKeepChars(50);

            // 构造4条assistant，第1条会被裁剪（不在protectedRecent=3范围）
            List<ChatMessage> messages = new ArrayList<>();
            messages.add(buildUserMsg("u0", "hello", OLD_TIME));
            messages.add(buildAssistantMsg("a0", text, "search", toolOutput, OLD_TIME));
            for (int i = 1; i <= 3; i++) {
                messages.add(buildAssistantMsgOnlyText("a" + i, "recent " + i, OLD_TIME));
            }

            snipConfig.setCacheTtlMinutes(1);
            L2SnipCompact snip = new L2SnipCompact(snipConfig, protectedTools);
            L2SnipCompact.L2SnipResult result = snip.compact(messages, 1000, 5000);

            assertEquals(1, result.getSnippedCount());
            // 硬清除后工具结果块保留：头部片段 + 清除标记（不再整块删除）
            ChatMessage compacted = result.getCompactedMessages().get(1);
            assertEquals(2, compacted.getParts().size());
            MessagePart toolPart = compacted.getParts().stream()
                    .filter(p -> p.getType() == MsgPartType.TOOL)
                    .findFirst().orElseThrow();
            String output = toolPart.getState().getOutput();
            assertTrue(output.startsWith(repeat("B", 50)), "应保留头部片段");
            assertTrue(output.contains("已清除"), "应含清除标记");
            assertTrue(output.length() < toolOutput.length(), "输出应被压缩");
            assertTrue(result.getTokensSaved() > 0);
        }

        @Test
        @DisplayName("硬清除时受保护工具结果不删除")
        void hardTrimProtectsSkillTool() {
            // skill不计入toolChars，占比=0，不触发裁剪
            String text = repeat("A", 100);
            String toolOutput = repeat("B", 300);

            List<ChatMessage> messages = new ArrayList<>();
            messages.add(buildUserMsg("u0", "hello", OLD_TIME));
            messages.add(buildAssistantMsg("a0", text, "skill", toolOutput, OLD_TIME));
            for (int i = 1; i <= 3; i++) {
                messages.add(buildAssistantMsgOnlyText("a" + i, "recent " + i, OLD_TIME));
            }

            snipConfig.setCacheTtlMinutes(1);
            L2SnipCompact snip = new L2SnipCompact(snipConfig, protectedTools);
            L2SnipCompact.L2SnipResult result = snip.compact(messages, 1000, 5000);

            assertEquals(0, result.getSnippedCount());
            assertEquals(2, result.getCompactedMessages().get(1).getParts().size());
        }
    }

    // ===== 软裁剪测试 =====

    @Nested
    @DisplayName("软裁剪 (30%-50%)")
    class SoftTrimTests {

        @Test
        @DisplayName("占比30%-50%时软裁剪，保留head+tail并插入截断标记")
        void softTrimKeepsHeadTail() {
            snipConfig.setHeadTailChars(50);
            // 文本200字符，工具输出108字符 → 108/308≈35%
            String text = repeat("A", 200);
            String toolOutput = repeat("X", 108);

            List<ChatMessage> messages = new ArrayList<>();
            messages.add(buildUserMsg("u0", "hello", OLD_TIME));
            messages.add(buildAssistantMsg("a0", text, "search", toolOutput, OLD_TIME));
            for (int i = 1; i <= 3; i++) {
                messages.add(buildAssistantMsgOnlyText("a" + i, "recent " + i, OLD_TIME));
            }

            snipConfig.setCacheTtlMinutes(1);
            L2SnipCompact snip = new L2SnipCompact(snipConfig, protectedTools);
            L2SnipCompact.L2SnipResult result = snip.compact(messages, 1000, 5000);

            assertEquals(1, result.getSnippedCount());
            ChatMessage compacted = result.getCompactedMessages().get(1);
            assertTrue(compacted.getParts().stream()
                    .anyMatch(p -> p.getType() == MsgPartType.TOOL));

            MessagePart toolPart = compacted.getParts().stream()
                    .filter(p -> p.getType() == MsgPartType.TOOL)
                    .findFirst().orElseThrow();
            String output = toolPart.getState().getOutput();
            assertTrue(output.contains("已截断"));
            assertTrue(output.contains("原文"));
            assertTrue(output.startsWith(repeat("X", 50)));
            assertTrue(output.endsWith(repeat("X", 50)));
        }

        @Test
        @DisplayName("软裁剪时受保护工具结果不被裁剪")
        void softTrimProtectsSkillTool() {
            // skill不计入toolChars，占比=0，不触发
            snipConfig.setHeadTailChars(50);
            String text = repeat("A", 100);
            String toolOutput = repeat("B", 200);

            List<ChatMessage> messages = new ArrayList<>();
            messages.add(buildUserMsg("u0", "hello", OLD_TIME));
            messages.add(buildAssistantMsg("a0", text, "skill", toolOutput, OLD_TIME));
            for (int i = 1; i <= 3; i++) {
                messages.add(buildAssistantMsgOnlyText("a" + i, "recent " + i, OLD_TIME));
            }

            snipConfig.setCacheTtlMinutes(1);
            L2SnipCompact snip = new L2SnipCompact(snipConfig, protectedTools);
            L2SnipCompact.L2SnipResult result = snip.compact(messages, 1000, 5000);

            assertEquals(0, result.getSnippedCount());
        }
    }

    // ===== 保护机制 =====

    @Nested
    @DisplayName("保护机制")
    class ProtectionTests {

        @Test
        @DisplayName("最近 protectedRecent 条 assistant 消息不裁剪")
        void protectedRecentNotSnipped() {
            snipConfig.setCacheTtlMinutes(1);
            snipConfig.setProtectedRecent(3);

            List<ChatMessage> messages = new ArrayList<>();
            messages.add(buildUserMsg("u0", "hello", OLD_TIME));
            // 4条assistant，最老1条会被裁剪
            messages.add(buildAssistantMsg("a0", repeat("A", 100),
                    "search", repeat("B", 400), OLD_TIME));
            for (int i = 1; i <= 3; i++) {
                messages.add(buildAssistantMsg("a" + i, repeat("A", 100),
                        "search", repeat("B", 400), OLD_TIME + i * 60_000L));
            }

            L2SnipCompact snip = new L2SnipCompact(snipConfig, protectedTools);
            L2SnipCompact.L2SnipResult result = snip.compact(messages, 1000, 5000);

            assertTrue(result.getSnippedCount() >= 1);
            // 最近3条完整保留
            for (int i = result.getCompactedMessages().size() - 3;
                 i < result.getCompactedMessages().size(); i++) {
                ChatMessage msg = result.getCompactedMessages().get(i);
                assertEquals(2, msg.getParts().size());
            }
        }

        @Test
        @DisplayName("缓存 TTL 内的消息跳过裁剪")
        void cacheTtlProtectsRecentMessages() {
            String text = repeat("A", 100);
            String toolOutput = repeat("B", 400);

            List<ChatMessage> messages = new ArrayList<>();
            messages.add(buildAssistantMsg("a-old", text, "search", toolOutput, OLD_TIME));
            messages.add(buildAssistantMsg("a-recent", text, "search", toolOutput, RECENT_TIME));

            snipConfig.setProtectedRecent(5);
            L2SnipCompact snip = new L2SnipCompact(snipConfig, protectedTools);
            L2SnipCompact.L2SnipResult result = snip.compact(messages, 1000, 5000);

            // RECENT_TIME的消息在TTL保护内，完整保留
            ChatMessage compactedRecent = result.getCompactedMessages().get(1);
            assertEquals(2, compactedRecent.getParts().size());
            assertEquals(toolOutput,
                    compactedRecent.getParts().stream()
                            .filter(p -> p.getType() == MsgPartType.TOOL)
                            .findFirst().orElseThrow()
                            .getState().getOutput());
        }
    }

    // ===== shouldProceedToL3 =====

    @Nested
    @DisplayName("shouldProceedToL3")
    class ProceedToL3Tests {

        @Test
        @DisplayName("截断后仍超限时 shouldProceedToL3=true")
        void proceedWhenOverLimit() {
            List<ChatMessage> messages = new ArrayList<>();
            messages.add(buildUserMsg("u0", "hello", OLD_TIME));
            messages.add(buildAssistantMsg("a0", repeat("A", 100),
                    "search", repeat("B", 400), OLD_TIME));
            for (int i = 1; i <= 3; i++) {
                messages.add(buildAssistantMsgOnlyText("a" + i, "recent", OLD_TIME));
            }

            snipConfig.setCacheTtlMinutes(1);
            L2SnipCompact snip = new L2SnipCompact(snipConfig, protectedTools);
            // 10000 > 5000 → 超限
            L2SnipCompact.L2SnipResult result = snip.compact(messages, 10000, 5000);
            assertTrue(result.shouldProceedToL3());
        }

        @Test
        @DisplayName("截断后不超限时 shouldProceedToL3=false")
        void noProceedWhenUnderLimit() {
            List<ChatMessage> messages = new ArrayList<>();
            messages.add(buildUserMsg("u0", "hello", OLD_TIME));
            messages.add(buildAssistantMsg("a0", repeat("A", 100),
                    "search", repeat("B", 400), OLD_TIME));
            for (int i = 1; i <= 3; i++) {
                messages.add(buildAssistantMsgOnlyText("a" + i, "recent", OLD_TIME));
            }

            snipConfig.setCacheTtlMinutes(1);
            L2SnipCompact snip = new L2SnipCompact(snipConfig, protectedTools);
            // 100 < 5000 → 不超限
            L2SnipCompact.L2SnipResult result = snip.compact(messages, 100, 5000);
            assertFalse(result.shouldProceedToL3());
        }
    }

    // ===== 阈值边界 =====

    @Nested
    @DisplayName("阈值边界")
    class ThresholdBoundaryTests {

        @Test
        @DisplayName("占比恰好50%执行硬清除")
        void exactly50PercentHardTrim() {
            // 200文本 + 200工具 → 200/400=50%
            String text = repeat("A", 200);
            String toolOutput = repeat("B", 200);

            List<ChatMessage> messages = new ArrayList<>();
            messages.add(buildUserMsg("u0", "hello", OLD_TIME));
            messages.add(buildAssistantMsg("a0", text, "search", toolOutput, OLD_TIME));
            for (int i = 1; i <= 3; i++) {
                messages.add(buildAssistantMsgOnlyText("a" + i, "recent", OLD_TIME));
            }

            snipConfig.setCacheTtlMinutes(1);
            snipConfig.setHardTrimKeepChars(50);
            L2SnipCompact snip = new L2SnipCompact(snipConfig, protectedTools);
            L2SnipCompact.L2SnipResult result = snip.compact(messages, 1000, 5000);

            assertEquals(1, result.getSnippedCount());
            // 50% 边界触发硬清除：工具结果保留头部片段 + 清除标记
            MessagePart toolPart = result.getCompactedMessages().get(1).getParts().stream()
                    .filter(p -> p.getType() == MsgPartType.TOOL)
                    .findFirst().orElseThrow();
            assertTrue(toolPart.getState().getOutput().contains("已清除"));
        }

        @Test
        @DisplayName("占比恰好30%执行软裁剪")
        void exactly30PercentSoftTrim() {
            snipConfig.setHeadTailChars(20);
            // 700文本 + 300工具 → 300/1000=30%
            String text = repeat("A", 700);
            String toolOutput = repeat("X", 300);

            List<ChatMessage> messages = new ArrayList<>();
            messages.add(buildUserMsg("u0", "hello", OLD_TIME));
            messages.add(buildAssistantMsg("a0", text, "search", toolOutput, OLD_TIME));
            for (int i = 1; i <= 3; i++) {
                messages.add(buildAssistantMsgOnlyText("a" + i, "recent", OLD_TIME));
            }

            snipConfig.setCacheTtlMinutes(1);
            L2SnipCompact snip = new L2SnipCompact(snipConfig, protectedTools);
            L2SnipCompact.L2SnipResult result = snip.compact(messages, 1000, 5000);

            assertEquals(1, result.getSnippedCount());
            assertTrue(result.getCompactedMessages().get(1).getParts().stream()
                    .anyMatch(p -> p.getType() == MsgPartType.TOOL));
        }

        @Test
        @DisplayName("占比低于30%不裁剪")
        void below30PercentNoTrim() {
            // 900文本 + 100工具 → 100/1000=10%
            String text = repeat("A", 900);
            String toolOutput = repeat("B", 100);

            List<ChatMessage> messages = new ArrayList<>();
            messages.add(buildUserMsg("u0", "hello", OLD_TIME));
            messages.add(buildAssistantMsg("a0", text, "search", toolOutput, OLD_TIME));
            for (int i = 1; i <= 3; i++) {
                messages.add(buildAssistantMsgOnlyText("a" + i, "recent", OLD_TIME));
            }

            snipConfig.setCacheTtlMinutes(1);
            L2SnipCompact snip = new L2SnipCompact(snipConfig, protectedTools);
            L2SnipCompact.L2SnipResult result = snip.compact(messages, 1000, 5000);

            assertEquals(0, result.getSnippedCount());
            assertEquals(toolOutput,
                    result.getCompactedMessages().get(1).getParts().stream()
                            .filter(p -> p.getType() == MsgPartType.TOOL)
                            .findFirst().orElseThrow()
                            .getState().getOutput());
        }
    }

    // ===== 多工具结果混合裁剪 =====

    @Nested
    @DisplayName("多工具结果混合裁剪")
    class MultiToolPartTests {

        @Test
        @DisplayName("一条消息包含多个工具结果，硬清除时全部删除非受保护的")
        void hardTrimRemovesAllUnprotectedToolParts() {
            // 100文本 + search300 + execute200 → toolChars=500, totalChars=600, 占比≈83%
            MessageInfo info = MessageInfo.builder()
                    .type(MessageInfo.MessageType.ASSISTANT)
                    .id("msg-multi").sessionId("test-session")
                    .createdAt(OLD_TIME).updatedAt(OLD_TIME).build();

            List<MessagePart> parts = new ArrayList<>();
            parts.add(MessagePart.builder().type(MsgPartType.TEXT).id("p1").sessionID("test-session")
                    .messageID("msg-multi").text(repeat("A", 100)).build());
            parts.add(MessagePart.builder().type(MsgPartType.TOOL).id("p2").sessionID("test-session")
                    .messageID("msg-multi").callID("c1").tool("search")
                    .state(ToolState.builder().status(ToolState.ToolStatus.COMPLETED)
                            .input(java.util.Map.of()).output(repeat("B", 300)).build()).build());
            parts.add(MessagePart.builder().type(MsgPartType.TOOL).id("p3").sessionID("test-session")
                    .messageID("msg-multi").callID("c2").tool("execute")
                    .state(ToolState.builder().status(ToolState.ToolStatus.COMPLETED)
                            .input(java.util.Map.of()).output(repeat("C", 200)).build()).build());

            ChatMessage msg = new ChatMessage(info, parts);

            List<ChatMessage> messages = new ArrayList<>();
            messages.add(buildUserMsg("u0", "hello", OLD_TIME));
            messages.add(msg);
            for (int i = 1; i <= 3; i++) {
                messages.add(buildAssistantMsgOnlyText("a" + i, "recent", OLD_TIME));
            }

            snipConfig.setCacheTtlMinutes(1);
            snipConfig.setHardTrimKeepChars(50);
            L2SnipCompact snip = new L2SnipCompact(snipConfig, protectedTools);
            L2SnipCompact.L2SnipResult result = snip.compact(messages, 1000, 5000);

            assertEquals(1, result.getSnippedCount());
            // 硬清除：所有非保护工具结果均替换为头部片段 + 清除标记
            ChatMessage compacted = result.getCompactedMessages().get(1);
            assertEquals(3, compacted.getParts().size());
            long trimmedTools = compacted.getParts().stream()
                    .filter(p -> p.getType() == MsgPartType.TOOL)
                    .filter(p -> p.getState().getOutput().contains("已清除"))
                    .count();
            assertEquals(2, trimmedTools, "search 与 execute 两个工具结果都应被硬清除截断");
        }

        @Test
        @DisplayName("一条消息中skill受保护不受硬清除影响")
        void skillProtectedInSameMessage() {
            // 100文本 + skill300(保护) + search200 → toolChars=200, totalChars=600, 占比≈33% → 软裁剪
            MessageInfo info = MessageInfo.builder()
                    .type(MessageInfo.MessageType.ASSISTANT)
                    .id("msg-mixed").sessionId("test-session")
                    .createdAt(OLD_TIME).updatedAt(OLD_TIME).build();

            List<MessagePart> parts = new ArrayList<>();
            parts.add(MessagePart.builder().type(MsgPartType.TEXT).id("p1").sessionID("test-session")
                    .messageID("msg-mixed").text(repeat("A", 100)).build());
            parts.add(MessagePart.builder().type(MsgPartType.TOOL).id("p2").sessionID("test-session")
                    .messageID("msg-mixed").callID("c1").tool("skill")
                    .state(ToolState.builder().status(ToolState.ToolStatus.COMPLETED)
                            .input(java.util.Map.of()).output(repeat("S", 300)).build()).build());
            parts.add(MessagePart.builder().type(MsgPartType.TOOL).id("p3").sessionID("test-session")
                    .messageID("msg-mixed").callID("c2").tool("search")
                    .state(ToolState.builder().status(ToolState.ToolStatus.COMPLETED)
                            .input(java.util.Map.of()).output(repeat("X", 200)).build()).build());

            ChatMessage msg = new ChatMessage(info, parts);

            List<ChatMessage> messages = new ArrayList<>();
            messages.add(buildUserMsg("u0", "hello", OLD_TIME));
            messages.add(msg);
            for (int i = 1; i <= 3; i++) {
                messages.add(buildAssistantMsgOnlyText("a" + i, "recent", OLD_TIME));
            }

            snipConfig.setCacheTtlMinutes(1);
            snipConfig.setHeadTailChars(20);
            L2SnipCompact snip = new L2SnipCompact(snipConfig, protectedTools);
            L2SnipCompact.L2SnipResult result = snip.compact(messages, 1000, 5000);

            ChatMessage compacted = result.getCompactedMessages().get(1);
            // skill保持完整
            MessagePart skillPart = compacted.getParts().stream()
                    .filter(p -> p.getType() == MsgPartType.TOOL && "skill".equals(p.getTool()))
                    .findFirst().orElseThrow();
            assertEquals(repeat("S", 300), skillPart.getState().getOutput());
        }
    }

    // ===== 不修改原始列表 =====

    @Test
    @DisplayName("compact 不修改原始消息列表")
    void doesNotModifyOriginalList() {
        String text = repeat("A", 100);
        String toolOutput = repeat("B", 400);

        List<ChatMessage> messages = new ArrayList<>();
        messages.add(buildUserMsg("u0", "hello", OLD_TIME));
        messages.add(buildAssistantMsg("a0", text, "search", toolOutput, OLD_TIME));
        for (int i = 1; i <= 3; i++) {
            messages.add(buildAssistantMsgOnlyText("a" + i, "recent", OLD_TIME));
        }

        snipConfig.setCacheTtlMinutes(1);
        L2SnipCompact snip = new L2SnipCompact(snipConfig, protectedTools);

        // 记录原始 output
        String originalOutput = messages.get(1).getParts().stream()
                .filter(p -> p.getType() == MsgPartType.TOOL)
                .findFirst().orElseThrow().getState().getOutput();

        snip.compact(messages, 1000, 5000);

        // 验证原始列表未被修改
        assertEquals(originalOutput, messages.get(1).getParts().stream()
                .filter(p -> p.getType() == MsgPartType.TOOL)
                .findFirst().orElseThrow().getState().getOutput());
    }
}