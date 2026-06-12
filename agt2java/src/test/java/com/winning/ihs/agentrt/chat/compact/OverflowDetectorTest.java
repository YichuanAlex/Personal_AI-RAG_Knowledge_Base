package com.winning.ihs.agentrt.chat.compact;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.core.config.CompactionConfig;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MsgPartType;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * OverflowDetector JUnit 5 测试类 — 覆盖溢出检测器的阈值计算和溢出判定。
 */
class OverflowDetectorTest {

    private OverflowDetector detector;
    private CompactionConfig defaultConfig;

    @BeforeEach
    void setUp() {
        detector = new OverflowDetector();
        defaultConfig = new CompactionConfig();
    }

    // ==== 辅助方法 ====

    private ChatMessage buildTextMessage(String text) {
        MessageInfo info = MessageInfo.infoBuilder()
                .type(MessageInfo.MessageType.USER)
                .id("msg_" + System.nanoTime()).sessionId("sess_test")
                .createdAt(System.currentTimeMillis())
                .updatedAt(System.currentTimeMillis()).build();
        MessagePart part = MessagePart.builder()
                .type(MsgPartType.TEXT)
                .id("part_" + System.nanoTime()).sessionID("sess_test")
                .messageID("msg_" + System.nanoTime()).text(text).build();
        return new ChatMessage(info, new ArrayList<>(List.of(part)));
    }

    /** 构建大量文本消息（确保估算 tokens 远超阈值） */
    private List<ChatMessage> buildLargeMessageList(int count) {
        List<ChatMessage> messages = new ArrayList<>();
        String baseParagraph = "关于架构设计和代码审查的详细讨论内容包含很多信息"
                + "我们需要仔细分析每一个模块的设计是否合理，代码是否符合规范要求"
                + "同时还要考虑性能优化、安全性检查、可维护性评估等多方面因素"
                + "这些讨论对于项目的长期发展至关重要，不能忽略任何细节问题"
                + "另外还需要关注用户体验、接口设计、数据流控制等关键环节"
                + "在测试方面要确保覆盖率达到标准，边界条件处理要完善"
                + "文档编写也需要同步进行，确保团队成员能理解设计意图和实现方案";
        String longText = baseParagraph.repeat(5);
        for (int i = 0; i < count; i++) {
            messages.add(buildTextMessage(longText + " [编号" + i + "]"));
        }
        return messages;
    }

    // ==== 1. calculateThreshold — 基本计算 ====

    @Test
    void calculateThreshold_preCheck_returnsCorrectValue() {
        // PRE_CHECK: modelTokenLimit * 0.80 - buffer
        // 128000 * 0.80 = 102400; 102400 - 13000 = 89400
        int threshold = detector.calculateThreshold(128000, EntryPoint.PRE_CHECK, defaultConfig);
        assertEquals(89400, threshold);
    }

    @Test
    void calculateThreshold_postCheck_returnsCorrectValue() {
        // POST_CHECK: modelTokenLimit * 0.85 - buffer
        // 128000 * 0.85 = 108800; 108800 - 13000 = 95800
        int threshold = detector.calculateThreshold(128000, EntryPoint.POST_CHECK, defaultConfig);
        assertEquals(95800, threshold);
    }

    @Test
    void calculateThreshold_ptlError_usesPostCheckRatio() {
        // PTL_ERROR 不是 PRE_CHECK，走 else 分支（postCheckRatio）
        int threshold = detector.calculateThreshold(128000, EntryPoint.PTL_ERROR, defaultConfig);
        assertEquals(95800, threshold);
    }

    @Test
    void calculateThreshold_nullEntryPoint_usesPreCheck() {
        // null 入口默认为 PRE_CHECK
        int threshold = detector.calculateThreshold(128000, null, defaultConfig);
        assertEquals(89400, threshold);
    }

    @Test
    void calculateThreshold_nullConfig_usesDefault() {
        // null 配置使用默认 CompactionConfig
        int threshold = detector.calculateThreshold(128000, EntryPoint.PRE_CHECK, null);
        assertEquals(89400, threshold);
    }

    @Test
    void calculateThreshold_customRatio_appliesCustomValues() {
        CompactionConfig customConfig = new CompactionConfig();
        customConfig.getOverflow().setPreCheckRatio(0.75);
        customConfig.getOverflow().setPostCheckRatio(0.90);
        customConfig.getAutoCompact().setAutoCompactBuffer(5000);

        // 128000 * 0.75 = 96000; 96000 - 5000 = 91000
        int threshold = detector.calculateThreshold(128000, EntryPoint.PRE_CHECK, customConfig);
        assertEquals(91000, threshold);

        // 128000 * 0.90 = 115200; 115200 - 5000 = 110200
        threshold = detector.calculateThreshold(128000, EntryPoint.POST_CHECK, customConfig);
        assertEquals(110200, threshold);
    }

    @Test
    void calculateThreshold_zeroBuffer_noBufferSubtraction() {
        CompactionConfig config = new CompactionConfig();
        config.getAutoCompact().setAutoCompactBuffer(0);

        int threshold = detector.calculateThreshold(128000, EntryPoint.PRE_CHECK, config);
        assertEquals(102400, threshold);
    }

    @Test
    void calculateThreshold_smallModelLimit_producesSmallThreshold() {
        int threshold = detector.calculateThreshold(4000, EntryPoint.PRE_CHECK, defaultConfig);
        // 4000 * 0.80 - 13000 为负，钳制为 0，避免 L5 等下游用负阈值误判
        assertEquals(0, threshold);
    }

    // ==== 2. isOverflow — 溢出判定 ====

    @Test
    void isOverflow_tokensAboveThreshold_returnsTrue() {
        // 构建大量消息使估算 tokens 远超阈值
        List<ChatMessage> messages = buildLargeMessageList(500);
        int threshold = detector.calculateThreshold(128000, EntryPoint.PRE_CHECK, defaultConfig);

        assertTrue(detector.isOverflow(messages, threshold));
    }

    @Test
    void isOverflow_tokensBelowThreshold_returnsFalse() {
        // 少量短消息，估算 tokens 低于阈值
        List<ChatMessage> messages = new ArrayList<>();
        messages.add(buildTextMessage("短消息"));
        int threshold = detector.calculateThreshold(128000, EntryPoint.PRE_CHECK, defaultConfig);

        assertFalse(detector.isOverflow(messages, threshold));
    }

    @Test
    void isOverflow_tokensEqualThreshold_returnsTrue() {
        // estimatedTokens >= threshold 为超限，等于也返回 true
        // 验证 >= 逻辑而非 > 逻辑
        List<ChatMessage> emptyMessages = Collections.emptyList();
        // 空消息列表 tokens=0, threshold 设为 0
        assertTrue(detector.isOverflow(emptyMessages, 0));
    }

    @Test
    void isOverflow_emptyMessages_belowPositiveThreshold() {
        List<ChatMessage> emptyMessages = Collections.emptyList();
        // 空消息 tokens=0, threshold=100 → 0 < 100 → 不超限
        assertFalse(detector.isOverflow(emptyMessages, 100));
    }

    @Test
    void isOverflow_emptyMessages_atZeroThreshold() {
        List<ChatMessage> emptyMessages = Collections.emptyList();
        // 空消息 tokens=0, threshold=0 → 0 >= 0 → 超限
        assertTrue(detector.isOverflow(emptyMessages, 0));
    }

    // ==== 3. estimateTokens — token 估算 ====

    @Test
    void estimateTokens_emptyList_returnsZero() {
        assertEquals(0, detector.estimateTokens(Collections.emptyList()));
    }

    @Test
    void estimateTokens_singleShortMessage_returnsSmallValue() {
        List<ChatMessage> messages = new ArrayList<>();
        messages.add(buildTextMessage("短消息"));
        int tokens = detector.estimateTokens(messages);
        assertTrue(tokens > 0);
        assertTrue(tokens < 1000);
    }

    @Test
    void estimateTokens_usesNeutralEstimate_withoutSafetyFactor() {
        List<ChatMessage> messages = buildLargeMessageList(20);
        int neutral = detector.estimateTokens(messages);
        int withSafety = L0TokenEstimatorV2.estimateTokens(messages);
        assertTrue(neutral < withSafety);
    }

    @Test
    void estimateTokens_largeList_returnsLargeValue() {
        List<ChatMessage> messages = buildLargeMessageList(200);
        int tokens = detector.estimateTokens(messages);
        assertTrue(tokens > 10000);
    }

    // ==== 4. calculateThreshold 与 isOverflow 联合验证 ====

    @Test
    void combinedFlow_preCheck_largeMessages_overflow() {
        List<ChatMessage> messages = buildLargeMessageList(500);
        int threshold = detector.calculateThreshold(128000, EntryPoint.PRE_CHECK, defaultConfig);
        assertTrue(detector.isOverflow(messages, threshold),
                "500条长消息在 PRE_CHECK 阈值(89400)下应超限");
    }

    @Test
    void combinedFlow_postCheck_smallMessages_notOverflow() {
        List<ChatMessage> messages = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            messages.add(buildTextMessage("短消息" + i));
        }
        int threshold = detector.calculateThreshold(128000, EntryPoint.POST_CHECK, defaultConfig);
        assertFalse(detector.isOverflow(messages, threshold),
                "5条短消息在 POST_CHECK 阈值(95800)下不应超限");
    }

    @Test
    void combinedFlow_preCheckThreshold_looserThanPostCheck() {
        int preThreshold = detector.calculateThreshold(128000, EntryPoint.PRE_CHECK, defaultConfig);
        int postThreshold = detector.calculateThreshold(128000, EntryPoint.POST_CHECK, defaultConfig);
        assertTrue(preThreshold < postThreshold,
                "PRE_CHECK 阈值(80%)应比 POST_CHECK 阈值(85%)更宽松（数值更小）");
    }
}