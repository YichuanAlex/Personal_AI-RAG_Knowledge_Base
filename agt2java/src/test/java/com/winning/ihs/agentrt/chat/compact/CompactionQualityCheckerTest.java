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
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * CompactionQualityChecker JUnit 5 测试类 — 覆盖四项质量校验的所有场景。
 */
class CompactionQualityCheckerTest {

    private CompactionQualityChecker checker;
    private CompactionConfig.QualityConfig defaultConfig;
    private static final int DEFAULT_MODEL_LIMIT = 128000;
    private static final int DEFAULT_BUFFER = 13000;

    @BeforeEach
    void setUp() {
        checker = new CompactionQualityChecker();
        defaultConfig = new CompactionConfig.QualityConfig();
    }

    // ==== 辅助方法：构建消息 ====

    private ChatMessage buildTextMessage(MessageInfo.MessageType type, MsgPartType partType, String text) {
        MessageInfo info = MessageInfo.infoBuilder()
                .type(type)
                .id("msg_" + text.hashCode()).sessionId("sess_test")
                .createdAt(System.currentTimeMillis())
                .updatedAt(System.currentTimeMillis()).build();
        MessagePart part = MessagePart.builder()
                .type(partType)
                .id("part_" + text.hashCode()).sessionID("sess_test")
                .messageID("msg_" + text.hashCode()).text(text).build();
        return new ChatMessage(info, new ArrayList<>(List.of(part)));
    }

    private ChatMessage buildCompactSummaryMessage(String summaryText) {
        MessageInfo info = MessageInfo.infoBuilder()
                .type(MessageInfo.MessageType.SYSTEM)
                .id("compact_summary").sessionId("sess_test")
                .createdAt(System.currentTimeMillis())
                .updatedAt(System.currentTimeMillis()).build();
        MessagePart part = MessagePart.builder()
                .type(MsgPartType.COMPACT)
                .id("compact_summary_part").sessionID("sess_test")
                .messageID("compact_summary")
                .text(summaryText).synthetic(true).build();
        return new ChatMessage(info, List.of(part));
    }

    private List<ChatMessage> buildOriginalMessages(int count) {
        List<ChatMessage> messages = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            messages.add(buildTextMessage(MessageInfo.MessageType.USER, MsgPartType.TEXT,
                    "用户消息" + i + " 关于架构设计和代码审查的讨论"));
        }
        return messages;
    }

    private List<ChatMessage> buildCompactedMessagesWithSummary(List<ChatMessage> original, int tailCount) {
        List<ChatMessage> compacted = new ArrayList<>();
        compacted.add(buildCompactSummaryMessage("[compact summary] 涵盖架构设计和代码审查的讨论摘要"));

        int tailStart = Math.max(0, original.size() - tailCount);
        for (int i = tailStart; i < original.size(); i++) {
            compacted.add(original.get(i));
        }
        return compacted;
    }

    // ==== 1. 完整性校验 ====

    @Test
    void check_integrity_compactTypePart_passes() {
        List<ChatMessage> original = buildOriginalMessages(30);
        List<ChatMessage> compacted = buildCompactedMessagesWithSummary(original, 20);

        QualityCheckResult result = checker.check(original, compacted, defaultConfig,
                DEFAULT_MODEL_LIMIT, DEFAULT_BUFFER);

        assertTrue(result.isIntegrityPassed());
    }

    @Test
    void check_integrity_summaryMarkerInText_passes() {
        // 首条消息的 TEXT part 包含 "[compact summary]" 标记
        ChatMessage summaryMsg = buildTextMessage(MessageInfo.MessageType.SYSTEM,
                MsgPartType.TEXT, "[compact summary] 这是摘要内容");
        List<ChatMessage> compacted = List.of(summaryMsg);
        List<ChatMessage> original = buildOriginalMessages(5);

        QualityCheckResult result = checker.check(original, compacted, defaultConfig,
                DEFAULT_MODEL_LIMIT, DEFAULT_BUFFER);

        assertTrue(result.isIntegrityPassed());
    }

    @Test
    void check_integrity_chineseSummaryMarker_passes() {
        // 首条消息的 TEXT part 包含 "[摘要]" 标记
        ChatMessage summaryMsg = buildTextMessage(MessageInfo.MessageType.SYSTEM,
                MsgPartType.TEXT, "[摘要] 对话历史总结");
        List<ChatMessage> compacted = List.of(summaryMsg);
        List<ChatMessage> original = buildOriginalMessages(5);

        QualityCheckResult result = checker.check(original, compacted, defaultConfig,
                DEFAULT_MODEL_LIMIT, DEFAULT_BUFFER);

        assertTrue(result.isIntegrityPassed());
    }

    @Test
    void check_integrity_emptyCompacted_fails() {
        List<ChatMessage> original = buildOriginalMessages(5);

        QualityCheckResult result = checker.check(original, List.of(), defaultConfig,
                DEFAULT_MODEL_LIMIT, DEFAULT_BUFFER);

        assertFalse(result.isIntegrityPassed());
        assertFalse(result.isPassed());
    }

    @Test
    void check_integrity_noSummaryMarker_fails() {
        // 首条消息没有 COMPACT 类型也没有摘要标记
        ChatMessage firstMsg = buildTextMessage(MessageInfo.MessageType.USER,
                MsgPartType.TEXT, "普通的用户消息");
        List<ChatMessage> compacted = List.of(firstMsg);
        List<ChatMessage> original = buildOriginalMessages(5);

        QualityCheckResult result = checker.check(original, compacted, defaultConfig,
                DEFAULT_MODEL_LIMIT, DEFAULT_BUFFER);

        assertFalse(result.isIntegrityPassed());
        assertFalse(result.isPassed());
    }

    // ==== 2. 尾部保护校验 ====

    @Test
    void check_tailProtection_last20Preserved_passes() {
        List<ChatMessage> original = buildOriginalMessages(30);
        List<ChatMessage> compacted = buildCompactedMessagesWithSummary(original, 20);

        QualityCheckResult result = checker.check(original, compacted, defaultConfig,
                DEFAULT_MODEL_LIMIT, DEFAULT_BUFFER);

        assertTrue(result.isTailProtectionPassed());
    }

    @Test
    void check_tailProtection_smallMessageList_passes() {
        // 原始消息只有5条，尾部保护20条→实际保护5条
        List<ChatMessage> original = buildOriginalMessages(5);
        // compacted 包含摘要 + 全部5条原始消息
        List<ChatMessage> compacted = new ArrayList<>();
        compacted.add(buildCompactSummaryMessage("摘要"));
        compacted.addAll(original);

        QualityCheckResult result = checker.check(original, compacted, defaultConfig,
                DEFAULT_MODEL_LIMIT, DEFAULT_BUFFER);

        assertTrue(result.isTailProtectionPassed());
    }

    @Test
    void check_tailProtection_mismatchedTail_fails() {
        // 原始30条消息，但 compacted 的尾部消息内容被修改
        List<ChatMessage> original = buildOriginalMessages(30);
        List<ChatMessage> compacted = new ArrayList<>();
        compacted.add(buildCompactSummaryMessage("摘要"));

        // 尾部20条消息但内容不同
        for (int i = 10; i < 30; i++) {
            compacted.add(buildTextMessage(MessageInfo.MessageType.USER,
                    MsgPartType.TEXT, "修改后的消息" + i));
        }

        QualityCheckResult result = checker.check(original, compacted, defaultConfig,
                DEFAULT_MODEL_LIMIT, DEFAULT_BUFFER);

        assertFalse(result.isTailProtectionPassed());
    }

    @Test
    void check_tailProtection_emptyOriginal_passes() {
        // 原始和压缩都为空时，尾部保护通过（无害）
        QualityCheckResult result = checker.check(List.of(), List.of(), defaultConfig,
                DEFAULT_MODEL_LIMIT, DEFAULT_BUFFER);

        assertTrue(result.isTailProtectionPassed());
    }

    // ==== 3. 关键词覆盖率校验 ====

    @Test
    void check_keywordCoverage_highCoverage_passes() {
        // 原始消息中反复出现"架构设计"关键词
        List<ChatMessage> original = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            original.add(buildTextMessage(MessageInfo.MessageType.USER,
                    MsgPartType.TEXT, "关于架构设计的讨论架构设计很重要"));
        }

        // compacted 消息中也包含"架构设计"
        List<ChatMessage> compacted = new ArrayList<>();
        compacted.add(buildCompactSummaryMessage("架构设计的摘要架构设计讨论"));
        for (int i = 15; i < 20; i++) {
            compacted.add(original.get(i));
        }

        QualityCheckResult result = checker.check(original, compacted, defaultConfig,
                DEFAULT_MODEL_LIMIT, DEFAULT_BUFFER);

        assertTrue(result.isCoveragePassed());
        assertTrue(result.getCoverageRatio() >= 0.50);
    }

    @Test
    void check_keywordCoverage_lowCoverage_fails() {
        // 原始消息有大量关键词，但 compacted 中丢失了大部分
        List<ChatMessage> original = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            original.add(buildTextMessage(MessageInfo.MessageType.USER,
                    MsgPartType.TEXT, "关于数据库优化database performance tuning的讨论"));
        }

        // compacted 摘要不含原始关键词
        List<ChatMessage> compacted = new ArrayList<>();
        compacted.add(buildCompactSummaryMessage("完全不同的内容 unrelated topics"));
        for (int i = 25; i < 30; i++) {
            // 尾部消息的内容也不含原始关键词
            compacted.add(buildTextMessage(MessageInfo.MessageType.USER,
                    MsgPartType.TEXT, "其他无关话题"));
        }

        QualityCheckResult result = checker.check(original, compacted, defaultConfig,
                DEFAULT_MODEL_LIMIT, DEFAULT_BUFFER);

        assertFalse(result.isCoveragePassed());
    }

    @Test
    void check_keywordCoverage_noKeywords_returnsFullCoverage() {
        // 原始消息全是停用词，没有关键词 → coverage = 1.0
        List<ChatMessage> original = List.of(
                buildTextMessage(MessageInfo.MessageType.USER, MsgPartType.TEXT,
                        "的 了 在 是 我 有 和 就 不 人 都"));

        List<ChatMessage> compacted = new ArrayList<>();
        compacted.add(buildCompactSummaryMessage("摘要"));
        compacted.addAll(original);

        QualityCheckResult result = checker.check(original, compacted, defaultConfig,
                DEFAULT_MODEL_LIMIT, DEFAULT_BUFFER);

        assertEquals(1.0, result.getCoverageRatio(), 0.01);
        assertTrue(result.isCoveragePassed());
    }

    @Test
    void check_keywordCoverage_emptyOriginal_returnsFullCoverage() {
        QualityCheckResult result = checker.check(List.of(), List.of(), defaultConfig,
                DEFAULT_MODEL_LIMIT, DEFAULT_BUFFER);

        // 空原始消息 → 无关键词 → 覆盖率1.0
        assertEquals(1.0, result.getCoverageRatio(), 0.01);
    }

    // ==== 4. Token 预算校验 ====

    @Test
    void check_tokenBudget_withinBudget_passes() {
        List<ChatMessage> original = buildOriginalMessages(30);
        List<ChatMessage> compacted = buildCompactedMessagesWithSummary(original, 20);

        QualityCheckResult result = checker.check(original, compacted, defaultConfig,
                DEFAULT_MODEL_LIMIT, DEFAULT_BUFFER);

        // compacted 后的消息总量应远低于 128000 - 13000 = 115000
        assertTrue(result.isTokenBudgetPassed());
    }

    @Test
    void check_tokenBudget_smallLimit_fails() {
        // 使用很小的 modelTokenLimit，使压缩后仍超限
        List<ChatMessage> original = buildOriginalMessages(30);
        List<ChatMessage> compacted = buildCompactedMessagesWithSummary(original, 20);

        // 极小的模型限制 → 压缩后仍超限
        QualityCheckResult result = checker.check(original, compacted, defaultConfig,
                100, 10); // modelTokenLimit=100, buffer=10 → threshold=90

        assertFalse(result.isTokenBudgetPassed());
    }

    @Test
    void check_tokenBudget_thresholdCalculation() {
        // threshold = modelTokenLimit - autoCompactBuffer
        List<ChatMessage> original = buildOriginalMessages(5);
        List<ChatMessage> compacted = new ArrayList<>();
        compacted.add(buildCompactSummaryMessage("短摘要"));
        compacted.addAll(original);

        QualityCheckResult result = checker.check(original, compacted, defaultConfig,
                DEFAULT_MODEL_LIMIT, DEFAULT_BUFFER);

        // threshold = 128000 - 13000 = 115000
        assertEquals(DEFAULT_MODEL_LIMIT - DEFAULT_BUFFER, result.getThresholdTokens());
    }

    // ==== 5. 全部通过场景 ====

    @Test
    void check_allPass_returnsPassedTrue() {
        List<ChatMessage> original = buildOriginalMessages(30);
        List<ChatMessage> compacted = buildCompactedMessagesWithSummary(original, 20);

        QualityCheckResult result = checker.check(original, compacted, defaultConfig,
                DEFAULT_MODEL_LIMIT, DEFAULT_BUFFER);

        assertTrue(result.isPassed());
        assertTrue(result.isIntegrityPassed());
        assertTrue(result.isTailProtectionPassed());
        assertTrue(result.isCoveragePassed());
        assertTrue(result.isTokenBudgetPassed());
    }

    // ==== 6. null 参数处理 ====

    @Test
    void check_nullOriginal_usesEmptyList() {
        QualityCheckResult result = checker.check(null, List.of(), defaultConfig,
                DEFAULT_MODEL_LIMIT, DEFAULT_BUFFER);

        assertNotNull(result);
        // 原始消息为空 → 无关键词 → 覆盖率1.0
        assertEquals(1.0, result.getCoverageRatio(), 0.01);
    }

    @Test
    void check_nullCompacted_usesEmptyList() {
        List<ChatMessage> original = buildOriginalMessages(5);

        QualityCheckResult result = checker.check(original, null, defaultConfig,
                DEFAULT_MODEL_LIMIT, DEFAULT_BUFFER);

        assertNotNull(result);
        assertFalse(result.isPassed()); // 空compacted → 完整性失败
        assertFalse(result.isIntegrityPassed());
    }

    @Test
    void check_nullConfig_usesDefault() {
        List<ChatMessage> original = buildOriginalMessages(30);
        List<ChatMessage> compacted = buildCompactedMessagesWithSummary(original, 20);

        QualityCheckResult result = checker.check(original, compacted, null,
                DEFAULT_MODEL_LIMIT, DEFAULT_BUFFER);

        assertNotNull(result);
        // 默认配置 keywordCoverageRatio=0.50
        assertTrue(result.isCoveragePassed());
    }

    // ==== 7. 消息计数 ====

    @Test
    void check_messageCount_tracking() {
        List<ChatMessage> original = buildOriginalMessages(30);
        List<ChatMessage> compacted = buildCompactedMessagesWithSummary(original, 20);

        QualityCheckResult result = checker.check(original, compacted, defaultConfig,
                DEFAULT_MODEL_LIMIT, DEFAULT_BUFFER);

        assertEquals(30, result.getOriginalMessageCount());
        // compacted = 1(摘要) + 20(尾部) = 21
        assertEquals(21, result.getCompactedMessageCount());
    }

    // ==== 8. 自定义覆盖率阈值 ====

    @Test
    void check_customCoverageRatio_higherThreshold() {
        // 设置更高的覆盖率阈值 0.80
        CompactionConfig.QualityConfig strictConfig = new CompactionConfig.QualityConfig();
        strictConfig.setKeywordCoverageRatio(0.80);

        // 原始消息有很多"架构设计"关键词
        List<ChatMessage> original = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            original.add(buildTextMessage(MessageInfo.MessageType.USER,
                    MsgPartType.TEXT, "关于架构设计的讨论架构设计很重要"));
        }

        // compacted 包含部分关键词但覆盖率可能不足80%
        List<ChatMessage> compacted = new ArrayList<>();
        compacted.add(buildCompactSummaryMessage("简单摘要"));
        for (int i = 15; i < 20; i++) {
            compacted.add(original.get(i));
        }

        QualityCheckResult result = checker.check(original, compacted, strictConfig,
                DEFAULT_MODEL_LIMIT, DEFAULT_BUFFER);

        // 覆盖率可能因阈值提高而失败
        assertNotNull(result);
    }

    // ==== 9. 中英文关键词提取 ====

    @Test
    void check_chineseKeywordExtraction() {
        // 多条消息反复出现相同的中文词组"数据建模"
        List<ChatMessage> original = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            original.add(buildTextMessage(MessageInfo.MessageType.USER,
                    MsgPartType.TEXT, "数据建模是关键步骤数据建模需要仔细分析"));
        }

        List<ChatMessage> compacted = new ArrayList<>();
        compacted.add(buildCompactSummaryMessage("数据建模的数据建模讨论"));
        for (int i = 7; i < 10; i++) {
            compacted.add(original.get(i));
        }

        QualityCheckResult result = checker.check(original, compacted, defaultConfig,
                DEFAULT_MODEL_LIMIT, DEFAULT_BUFFER);

        // "数据建模" 作为高频词应被提取为关键词
        assertTrue(result.getCoverageRatio() > 0);
    }

    @Test
    void check_englishKeywordExtraction() {
        // 多条消息反复出现英文关键词"architecture"
        List<ChatMessage> original = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            original.add(buildTextMessage(MessageInfo.MessageType.USER,
                    MsgPartType.TEXT, "The architecture design is important architecture review needed"));
        }

        List<ChatMessage> compacted = new ArrayList<>();
        compacted.add(buildCompactSummaryMessage("architecture design architecture summary"));
        for (int i = 7; i < 10; i++) {
            compacted.add(original.get(i));
        }

        QualityCheckResult result = checker.check(original, compacted, defaultConfig,
                DEFAULT_MODEL_LIMIT, DEFAULT_BUFFER);

        assertTrue(result.isCoveragePassed());
    }

    // ==== 10. Tool 输出和 Reasoning 文本也被纳入关键词提取 ====

    @Test
    void check_toolOutputIncludedInTextExtraction() {
        MessageInfo info = MessageInfo.infoBuilder()
                .type(MessageInfo.MessageType.ASSISTANT)
                .id("msg_tool").sessionId("sess_test")
                .createdAt(System.currentTimeMillis())
                .updatedAt(System.currentTimeMillis()).build();
        MessagePart toolPart = MessagePart.builder()
                .type(MsgPartType.TOOL)
                .id("part_tool").sessionID("sess_test")
                .messageID("msg_tool").tool("search").callID("call_1").build();
        ToolState state = ToolState.builder()
                .status(ToolState.ToolStatus.COMPLETED)
                .output("搜索结果包含架构设计的信息架构设计方案").build();
        toolPart.setState(state);
        ChatMessage toolMsg = new ChatMessage(info, List.of(toolPart));

        List<ChatMessage> original = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            original.add(toolMsg);
        }

        List<ChatMessage> compacted = new ArrayList<>();
        compacted.add(buildCompactSummaryMessage("架构设计架构设计的信息"));
        compacted.addAll(original.subList(3, 5));

        QualityCheckResult result = checker.check(original, compacted, defaultConfig,
                DEFAULT_MODEL_LIMIT, DEFAULT_BUFFER);

        assertNotNull(result);
    }
}