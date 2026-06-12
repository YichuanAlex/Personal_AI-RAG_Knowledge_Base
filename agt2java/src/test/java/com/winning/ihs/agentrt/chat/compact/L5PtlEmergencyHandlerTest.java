package com.winning.ihs.agentrt.chat.compact;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.core.config.CompactionConfig;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MsgPartType;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("L5PtlEmergencyHandler 测试")
class L5PtlEmergencyHandlerTest {

    private L5PtlEmergencyHandler handler;
    private CompactionConfig.EmergencyConfig config;

    @BeforeEach
    void setUp() {
        handler = new L5PtlEmergencyHandler();
        config = new CompactionConfig.EmergencyConfig();
        // 默认值: foldThresholdChars=5000, keepEmergency=5, ptlRetryDiscardRatio=0.20, ptlMaxRetries=3
    }

    // === 辅助方法 ===

    /** 构造一条消息 */
    private ChatMessage buildMessage(MessageInfo.MessageType type, String id, String text) {
        MessageInfo info = MessageInfo.infoBuilder()
                .type(type)
                .id(id).sessionId("sess_test")
                .createdAt(System.currentTimeMillis())
                .updatedAt(System.currentTimeMillis())
                .build();
        MessagePart part = MessagePart.builder()
                .type(MsgPartType.TEXT).id("part_" + id).sessionID("sess_test")
                .messageID(id).text(text).build();
        return new ChatMessage(info, new ArrayList<>(List.of(part)));
    }

    /** 构造一条大文本消息（超过折叠阈值） */
    private ChatMessage buildLargeTextMessage(MessageInfo.MessageType type, String id, int charCount) {
        String largeText = "a".repeat(charCount);
        return buildMessage(type, id, largeText);
    }

    /** 估算一条消息的 token 数（简化，chars/3） */
    private int roughTokenCount(ChatMessage msg) {
        int chars = 0;
        if (msg.getParts() != null) {
            for (MessagePart part : msg.getParts()) {
                if (part.getText() != null) {
                    chars += part.getText().length();
                }
            }
        }
        return chars / 3;
    }

    // === 测试嵌套类 ===

    @Nested
    @DisplayName("折叠大文本块")
    class FoldLargeBlocks {

        @Test
        @DisplayName("超过 5000 字符的文本块 → 折叠并保留 head/tail 片段")
        void foldTextExceedingThreshold() {
            ChatMessage largeMsg = buildLargeTextMessage(MessageInfo.MessageType.USER, "msg_large", 6000);
            ChatMessage normalMsg = buildMessage(MessageInfo.MessageType.USER, "msg_normal", "hello");

            // 使用一个很大的 modelTokenLimit 确保不会触发 PTL 重试
            L5EmergencyResult result = handler.handle(
                    List.of(normalMsg, largeMsg), config, 500000);

            assertThat(result.isFatal()).isFalse();

            // 折叠后应包含折叠标记，且保留头部片段（不再是纯占位替换）
            boolean hasFoldMarker = false;
            for (ChatMessage msg : result.getMessages()) {
                for (MessagePart part : msg.getParts()) {
                    if (part.getText() != null && part.getText().contains("[已折叠: 原文 6000 字符]")) {
                        hasFoldMarker = true;
                        assertThat(part.getText().length())
                                .as("折叠后应保留 head/tail 片段而非纯占位")
                                .isGreaterThan("[已折叠: 原文 6000 字符]".length());
                        assertThat(part.getText().length()).isLessThan(6000);
                    }
                }
            }
            assertThat(hasFoldMarker).isTrue();
        }

        @Test
        @DisplayName("不超过 5000 字符的文本块保持原样")
        void keepTextBelowThreshold() {
            ChatMessage normalMsg = buildMessage(MessageInfo.MessageType.USER, "msg_normal", "short text");

            L5EmergencyResult result = handler.handle(
                    List.of(normalMsg), config, 500000);

            assertThat(result.isFatal()).isFalse();

            // 所有文本应保持原样，不含 "[已折叠]"
            for (ChatMessage msg : result.getMessages()) {
                for (MessagePart part : msg.getParts()) {
                    if (part.getType() == MsgPartType.TEXT && part.getText() != null) {
                        assertThat(part.getText()).doesNotStartWith("[已折叠:");
                    }
                }
            }
        }
    }

    @Nested
    @DisplayName("保留最近 keepEmergency 条消息")
    class KeepRecentMessages {

        @Test
        @DisplayName("保留 system 消息 + 最近 5 条消息")
        void keepSystemAndRecent5() {
            ChatMessage systemMsg = buildMessage(MessageInfo.MessageType.SYSTEM, "msg_sys", "system prompt");
            List<ChatMessage> messages = new ArrayList<>();
            messages.add(systemMsg);

            for (int i = 1; i <= 10; i++) {
                messages.add(buildMessage(MessageInfo.MessageType.USER, "msg_u" + i, "user " + i));
            }

            L5EmergencyResult result = handler.handle(messages, config, 500000);

            assertThat(result.isFatal()).isFalse();

            // system 消息必须保留
            boolean hasSystem = result.getMessages().stream()
                    .anyMatch(m -> m.getInfo().getType() == MessageInfo.MessageType.SYSTEM);
            assertThat(hasSystem).isTrue();

            // 保留的消息数 = 1(system) + 1(丢弃段摘要) + 5(recent) = 7
            assertThat(result.getMessages().size()).isEqualTo(7);

            // 丢弃段摘要应包含被丢弃消息的首部片段
            boolean hasDigest = result.getMessages().stream()
                    .anyMatch(m -> m.getParts() != null && m.getParts().stream()
                            .anyMatch(p -> p.getText() != null
                                    && p.getText().contains("[紧急压缩·历史摘要]")
                                    && p.getText().contains("user 1")));
            assertThat(hasDigest).as("应生成含被丢弃消息片段的摘要").isTrue();
        }

        @Test
        @DisplayName("消息数不足 keepEmergency 时全部保留")
        void fewerThanKeepEmergency() {
            ChatMessage systemMsg = buildMessage(MessageInfo.MessageType.SYSTEM, "msg_sys", "system");
            ChatMessage user1 = buildMessage(MessageInfo.MessageType.USER, "msg_u1", "u1");
            ChatMessage user2 = buildMessage(MessageInfo.MessageType.USER, "msg_u2", "u2");

            L5EmergencyResult result = handler.handle(
                    List.of(systemMsg, user1, user2), config, 500000);

            assertThat(result.isFatal()).isFalse();
            assertThat(result.getMessages().size()).isEqualTo(3);
            assertThat(result.getRetryCount()).isEqualTo(0);
        }
    }

    @Nested
    @DisplayName("PTL 重试循环")
    class PtlRetryLoop {

        @Test
        @DisplayName("折叠+保留后不再超限 → 返回 ok, retryCount=0")
        void noRetryNeededAfterFoldAndKeep() {
            // 构造消息量远小于 modelTokenLimit
            ChatMessage systemMsg = buildMessage(MessageInfo.MessageType.SYSTEM, "msg_sys", "system");
            ChatMessage user1 = buildMessage(MessageInfo.MessageType.USER, "msg_u1", "hello");

            L5EmergencyResult result = handler.handle(
                    List.of(systemMsg, user1), config, 500000);

            assertThat(result.isFatal()).isFalse();
            assertThat(result.getRetryCount()).isEqualTo(0);
        }

        @Test
        @DisplayName("首次超限 → 丢弃最旧 20% → 如果仍超限继续重试")
        void ptlRetryDiscardsOldestMessages() {
            // 构造大量消息使 token 超限
            // 使用极小的 modelTokenLimit 来强制触发 PTL 重试
            List<ChatMessage> messages = new ArrayList<>();
            messages.add(buildMessage(MessageInfo.MessageType.SYSTEM, "msg_sys", "system"));

            for (int i = 1; i <= 20; i++) {
                messages.add(buildMessage(MessageInfo.MessageType.USER, "msg_u" + i,
                        "user message " + i + " with some content to add tokens"));
            }

            // modelTokenLimit 设置为极小值，迫使超限
            L5EmergencyResult result = handler.handle(messages, config, 10);

            // 应有重试
            assertThat(result.getRetryCount()).isGreaterThan(0);
        }

        @Test
        @DisplayName("3次重试后仍超限 → FATAL")
        void ptlRetryFatalAfterMaxRetries() {
            List<ChatMessage> messages = new ArrayList<>();
            messages.add(buildMessage(MessageInfo.MessageType.SYSTEM, "msg_sys", "system"));

            // 构造足够大的消息确保即使丢弃后仍超限
            for (int i = 1; i <= 50; i++) {
                messages.add(buildLargeTextMessage(MessageInfo.MessageType.USER, "msg_u" + i, 5000));
            }

            // 极小的 modelTokenLimit
            L5EmergencyResult result = handler.handle(messages, config, 5);

            assertThat(result.isFatal()).isTrue();
            assertThat(result.getRetryCount()).isEqualTo(config.getPtlMaxRetries());
        }

        @Test
        @DisplayName("重试后不再超限 → ok, retryCount 为重试次数")
        void ptlRetryOkAfterSomeRetries() {
            List<ChatMessage> messages = new ArrayList<>();
            messages.add(buildMessage(MessageInfo.MessageType.SYSTEM, "msg_sys", "system"));

            // 10 条消息，每条约 30 chars ≈ 10 tokens
            for (int i = 1; i <= 10; i++) {
                messages.add(buildMessage(MessageInfo.MessageType.USER, "msg_u" + i, "short msg " + i));
            }

            // modelTokenLimit 设为需要丢弃一些消息才能满足的值
            // 10条消息约 ≈ L0TokenEstimatorV2 估算约 30-40 tokens (含安全系数)
            // 设为 20 迫使丢弃一些消息
            L5EmergencyResult result = handler.handle(messages, config, 20);

            // 不再超限时返回 ok
            assertThat(result.isFatal()).isFalse();
        }
    }

    @Nested
    @DisplayName("到达层数")
    class LayerReached {

        @Test
        @DisplayName("L5 处理后 layerReached=5")
        void layerReachedIs5() {
            ChatMessage systemMsg = buildMessage(MessageInfo.MessageType.SYSTEM, "msg_sys", "system");
            ChatMessage userMsg = buildMessage(MessageInfo.MessageType.USER, "msg_u1", "hello");

            L5EmergencyResult result = handler.handle(
                    List.of(systemMsg, userMsg), config, 500000);

            assertThat(result.getLayerReached()).isEqualTo(5);
        }
    }

    @Nested
    @DisplayName("边界条件")
    class EdgeCases {

        @Test
        @DisplayName("仅 system 消息 → ok, retryCount=0")
        void onlySystemMessages() {
            ChatMessage systemMsg = buildMessage(MessageInfo.MessageType.SYSTEM, "msg_sys", "system");

            L5EmergencyResult result = handler.handle(
                    List.of(systemMsg), config, 500000);

            assertThat(result.isFatal()).isFalse();
            assertThat(result.getRetryCount()).isEqualTo(0);
            assertThat(result.getMessages().size()).isEqualTo(1);
        }

        @Test
        @DisplayName("空消息列表 → ok, retryCount=0")
        void emptyMessages() {
            L5EmergencyResult result = handler.handle(
                    List.of(), config, 500000);

            assertThat(result.isFatal()).isFalse();
            assertThat(result.getRetryCount()).isEqualTo(0);
            assertThat(result.getMessages().size()).isEqualTo(0);
        }
    }
}