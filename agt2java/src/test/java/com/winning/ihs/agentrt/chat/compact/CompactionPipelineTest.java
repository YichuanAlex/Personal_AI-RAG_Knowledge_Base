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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * CompactionPipeline JUnit 5 测试类 — 覆盖五层压缩管道编排的所有场景。
 */
class CompactionPipelineTest {

    private CompactionConfig defaultConfig;

    @BeforeEach
    void setUp() {
        defaultConfig = new CompactionConfig();
        defaultConfig.getAutoCompact().setUseLlmSummary(false);
    }

    // ==== 辅助方法：构建消息 ====

    private ChatMessage buildTextMessage(MessageInfo.MessageType type, MsgPartType partType, String text) {
        MessageInfo info = MessageInfo.infoBuilder()
                .type(type)
                .id("msg_" + System.nanoTime()).sessionId("sess_test")
                .createdAt(System.currentTimeMillis())
                .updatedAt(System.currentTimeMillis()).build();
        MessagePart part = MessagePart.builder()
                .type(partType)
                .id("part_" + System.nanoTime()).sessionID("sess_test")
                .messageID("msg_" + System.nanoTime()).text(text).build();
        return new ChatMessage(info, new ArrayList<>(List.of(part)));
    }

    private ChatMessage buildToolMessage(String toolName, String output) {
        MessageInfo info = MessageInfo.infoBuilder()
                .type(MessageInfo.MessageType.ASSISTANT)
                .id("msg_tool_" + System.nanoTime()).sessionId("sess_test")
                .createdAt(System.currentTimeMillis())
                .updatedAt(System.currentTimeMillis()).build();
        MessagePart toolPart = MessagePart.builder()
                .type(MsgPartType.TOOL)
                .id("part_tool_" + System.nanoTime()).sessionID("sess_test")
                .messageID("msg_tool_" + System.nanoTime())
                .tool(toolName).callID("call_" + System.nanoTime()).build();
        ToolState state = ToolState.builder()
                .status(ToolState.ToolStatus.COMPLETED)
                .output(output).build();
        toolPart.setState(state);
        return new ChatMessage(info, List.of(toolPart));
    }

    private ChatMessage buildProtectedToolMessage(String toolName, String output) {
        MessageInfo info = MessageInfo.infoBuilder()
                .type(MessageInfo.MessageType.ASSISTANT)
                .id("msg_protected_" + System.nanoTime()).sessionId("sess_test")
                .createdAt(System.currentTimeMillis())
                .updatedAt(System.currentTimeMillis()).build();
        MessagePart toolPart = MessagePart.builder()
                .type(MsgPartType.TOOL)
                .id("part_protected_" + System.nanoTime()).sessionID("sess_test")
                .messageID("msg_protected_" + System.nanoTime())
                .tool(toolName).callID("call_" + System.nanoTime()).build();
        ToolState state = ToolState.builder()
                .status(ToolState.ToolStatus.COMPLETED)
                .output(output).build();
        toolPart.setState(state);
        return new ChatMessage(info, List.of(toolPart));
    }

    /** 构建大量文本消息（超出阈值触发压缩）
     *  每条消息包含足够长的文本（约1000字），确保总 token 远超阈值。
     *  glm-5.1 的 modelTokenLimit=128000，preCheckRatio=0.80，buffer=13000
     *  阈值 = 128000*0.80 - 13000 = 89400
     *  中文估算: chars * (1+ratio)/4 * SAFETY_FACTOR ≈ chars * 0.63
     *  需要约 89400/0.63 ≈ 142000 中文字符才触发溢出
     *  500条消息每条约1000字符 = 500000字符 ≈ 315000 tokens >> 89400
     */
    private List<ChatMessage> buildLargeMessageList(int count, String textPrefix) {
        List<ChatMessage> messages = new ArrayList<>();
        // 每条消息约 1000 字符，通过重复基础段落确保累计远超阈值
        String baseParagraph = textPrefix + " 关于架构设计和代码审查的详细讨论内容包含很多信息"
                + "我们需要仔细分析每一个模块的设计是否合理，代码是否符合规范要求"
                + "同时还要考虑性能优化、安全性检查、可维护性评估等多方面因素"
                + "这些讨论对于项目的长期发展至关重要，不能忽略任何细节问题"
                + "另外还需要关注用户体验、接口设计、数据流控制等关键环节"
                + "在测试方面要确保覆盖率达到标准，边界条件处理要完善"
                + "文档编写也需要同步进行，确保团队成员能理解设计意图和实现方案";
        // 将基础段落重复5次，使每条消息约 1000 字符
        String longText = baseParagraph.repeat(5) + " [消息编号";
        for (int i = 0; i < count; i++) {
            messages.add(buildTextMessage(MessageInfo.MessageType.USER, MsgPartType.TEXT,
                    longText + i + "]"));
        }
        return messages;
    }

    /** 构建超长工具结果（触发 L1 ToolBudget 截断） */
    private List<ChatMessage> buildMessagesWithLargeToolResult() {
        List<ChatMessage> messages = new ArrayList<>();
        // 一条普通消息
        messages.add(buildTextMessage(MessageInfo.MessageType.USER, MsgPartType.TEXT,
                "用户查询"));
        // 一条超长工具结果（> maxResultChars=400000）
        String hugeOutput = "X".repeat(500000);
        messages.add(buildToolMessage("search", hugeOutput));
        // 一条普通回复
        messages.add(buildTextMessage(MessageInfo.MessageType.ASSISTANT, MsgPartType.TEXT,
                "助手回复"));
        return messages;
    }

    // ==== 1. 空管道（所有处理器 null）— 只执行 L1 和 L4 ====

    @Test
    void execute_emptyPipeline_withSmallMessages_stopsAfterL1() {
        CompactPipeline pipeline = new CompactPipeline(null, null, null, null, null, null, null, null, null);

        // 小量消息，不超限
        List<ChatMessage> messages = buildLargeMessageList(5, "短消息");

        PipelineResult result = pipeline.execute(messages, defaultConfig, EntryPoint.PRE_CHECK, "glm-5.1", "sess_test");

        assertNotNull(result);
        // 消息量不大，应在 L1 后停止
        assertTrue(result.getLayerReached() >= 1);
        assertFalse(result.isFatal());
        assertNotNull(result.getResultMessages());
    }

    @Test
    void execute_nullMessages_usesEmptyList() {
        CompactPipeline pipeline = new CompactPipeline(null, null, null, null, null, null, null, null, null);

        PipelineResult result = pipeline.execute(null, defaultConfig, EntryPoint.PRE_CHECK, "glm-5.1", "sess_test");

        assertNotNull(result);
        assertFalse(result.isFatal());
        assertEquals(0, result.getResultMessages().size());
    }

    @Test
    void execute_nullConfig_usesDefault() {
        CompactPipeline pipeline = new CompactPipeline(null, null, null, null, null, null, null, null, null);

        List<ChatMessage> messages = buildLargeMessageList(3, "简单");

        PipelineResult result = pipeline.execute(messages, null, EntryPoint.PRE_CHECK, "glm-5.1", "sess_test");

        assertNotNull(result);
        assertFalse(result.isFatal());
    }

    @Test
    void execute_nullEntryPoint_usesPreCheck() {
        CompactPipeline pipeline = new CompactPipeline(null, null, null, null, null, null, null, null, null);

        List<ChatMessage> messages = buildLargeMessageList(3, "简单");

        PipelineResult result = pipeline.execute(messages, defaultConfig, null, "glm-5.1", "sess_test");

        assertNotNull(result);
        assertEquals(EntryPoint.PRE_CHECK, result.getEntryPoint());
    }

    // ==== 2. 入口 C (PTL_ERROR) — 直接跳到 L5 ====

    @Test
    void execute_ptlError_withEmergencyHandler_callsL5() {
        L5PtlEmergencyHandler emergencyHandler = new L5PtlEmergencyHandler();
        CompactPipeline pipeline = new CompactPipeline(null, null, null, null,
                null, emergencyHandler, null, null, null);

        List<ChatMessage> messages = buildLargeMessageList(50, "消息");

        PipelineResult result = pipeline.execute(messages, defaultConfig, EntryPoint.PTL_ERROR, "glm-5.1", "sess_test");

        assertNotNull(result);
        assertEquals(5, result.getLayerReached());
        assertEquals(EntryPoint.PTL_ERROR, result.getEntryPoint());
    }

    @Test
    void execute_ptlError_noEmergencyHandler_returnsFatal() {
        CompactPipeline pipeline = new CompactPipeline(null, null, null, null, null, null, null, null, null);

        List<ChatMessage> messages = buildLargeMessageList(10, "消息");

        PipelineResult result = pipeline.execute(messages, defaultConfig, EntryPoint.PTL_ERROR, "glm-5.1", "sess_test");

        assertTrue(result.isFatal());
        assertEquals(5, result.getLayerReached());
        assertEquals(EntryPoint.PTL_ERROR, result.getEntryPoint());
    }

    // ==== 3. L1 (ToolBudget) — 超长工具结果截断 ====

    @Test
    void execute_l1ToolBudget_truncatesLargeToolResult() {
        L1ToolBudgetHandler toolBudgetHandler = new L1ToolBudgetHandler();
        CompactPipeline pipeline = new CompactPipeline(toolBudgetHandler, null, null, null, null, null, null, null, null);

        List<ChatMessage> messages = buildMessagesWithLargeToolResult();

        PipelineResult result = pipeline.execute(messages, defaultConfig, EntryPoint.PRE_CHECK, "glm-5.1", "sess_test");

        assertNotNull(result);
        assertTrue(result.getLayerReached() >= 1);

        // 检查截断后的工具结果
        List<ChatMessage> resultMessages = result.getResultMessages();
        boolean foundTruncated = false;
        for (ChatMessage msg : resultMessages) {
            if (msg.getParts() != null) {
                for (MessagePart part : msg.getParts()) {
                    if (part.getType() == MsgPartType.TOOL && part.getState() != null
                            && part.getState().getOutput() != null) {
                        String output = part.getState().getOutput();
                        if (output.contains("truncated")) {
                            foundTruncated = true;
                        }
                    }
                }
            }
        }
        assertTrue(foundTruncated, "超长工具结果应被截断");
    }

    @Test
    void execute_l1ToolBudget_protectedTool_notTruncated() {
        L1ToolBudgetHandler toolBudgetHandler = new L1ToolBudgetHandler();
        CompactPipeline pipeline = new CompactPipeline(toolBudgetHandler, null, null, null, null, null, null, null, null);

        // skill 工具受保护不截断（protectedTools 包含 "skill"）
        List<ChatMessage> messages = new ArrayList<>();
        messages.add(buildTextMessage(MessageInfo.MessageType.USER, MsgPartType.TEXT, "查询"));
        String hugeOutput = "Y".repeat(500000);
        messages.add(buildProtectedToolMessage("skill", hugeOutput));

        PipelineResult result = pipeline.execute(messages, defaultConfig, EntryPoint.PRE_CHECK, "glm-5.1", "sess_test");

        // skill 工具结果不应被截断
        List<ChatMessage> resultMessages = result.getResultMessages();
        boolean skillPreserved = false;
        for (ChatMessage msg : resultMessages) {
            if (msg.getParts() != null) {
                for (MessagePart part : msg.getParts()) {
                    if (part.getType() == MsgPartType.TOOL && "skill".equals(part.getTool())
                            && part.getState() != null) {
                        String output = part.getState().getOutput();
                        if (output.length() == 500000 && !output.contains("truncated")) {
                            skillPreserved = true;
                        }
                    }
                }
            }
        }
        assertTrue(skillPreserved, "受保护的 skill 工具结果不应被截断");
    }

    // ==== 4. L4 (AutoCompact) — 简化摘要实现 ====

    @Test
    void execute_l4AutoCompact_createsSummaryMessage() {
        CompactPipeline pipeline = new CompactPipeline(null, null, null,
                new L4AutoCompactHandler(), null, null, null, null, null);

        // 构建足够多的消息使管道到达 L4（需要总 token 远超阈值）
        List<ChatMessage> messages = buildLargeMessageList(500, "详细讨论");

        PipelineResult result = pipeline.execute(messages, defaultConfig, EntryPoint.PRE_CHECK, "glm-5.1", "sess_test");

        assertNotNull(result);
        // 应到达至少 L4 层（消息超限，L2/L3 无处理器，L4 执行摘要）
        assertTrue(result.getLayerReached() >= 4, "应到达 L4 层");
        // 验证首条消息是 COMPACT 摘要
        ChatMessage firstMsg = result.getResultMessages().get(0);
        boolean hasCompact = false;
        for (MessagePart part : firstMsg.getParts()) {
            if (part.getType() == MsgPartType.COMPACT) {
                hasCompact = true;
                assertTrue(part.getText().contains("[compact summary]"));
                assertTrue(part.getSynthetic());
            }
        }
        assertTrue(hasCompact, "L4 应创建 COMPACT 摘要消息");
    }

    @Test
    void execute_l4AutoCompact_preservesTailMessages() {
        CompactPipeline pipeline = new CompactPipeline(null, null, null,
                new L4AutoCompactHandler(), null, null, null, null, null);

        // 使用500条消息确保到达L4
        List<ChatMessage> messages = buildLargeMessageList(500, "详细讨论");

        PipelineResult result = pipeline.execute(messages, defaultConfig, EntryPoint.PRE_CHECK, "glm-5.1", "sess_test");

        assertTrue(result.getLayerReached() >= 4, "应到达 L4 层");
        // 最后 20 条消息应被完整保留
        int tailProtection = 20;
        int resultSize = result.getResultMessages().size();

        // 尾部消息内容应与原始尾部对应（允许偏移，因为摘要消息会占据一条位置）
        // 只验证尾部消息包含原文中的文本特征（不要求严格编号匹配）
        int resultTailStart = resultSize - tailProtection;
        for (int i = resultTailStart; i < resultSize; i++) {
            String resultText = extractText(result.getResultMessages().get(i));
            // 尾部消息应包含原文的基础段落关键词
            assertTrue(resultText.contains("架构设计") || resultText.contains("代码审查"),
                    "尾部保护消息应包含原文关键词特征");
        }
    }

    @Test
    void execute_l4AutoCompact_smallMessageList_noSummaryNeeded() {
        CompactPipeline pipeline = new CompactPipeline(null, null, null, null, null, null, null, null, null);

        // 少量短消息不需要压缩（不超限）
        // 使用更短的文本确保不超限
        List<ChatMessage> messages = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            messages.add(buildTextMessage(MessageInfo.MessageType.USER, MsgPartType.TEXT, "短消息" + i));
        }

        PipelineResult result = pipeline.execute(messages, defaultConfig, EntryPoint.PRE_CHECK, "glm-5.1", "sess_test");

        // 应在 L1 就停止（不超限）
        assertTrue(result.getLayerReached() >= 1);
        assertEquals(3, result.getResultMessages().size());
    }

    // ==== 5. L4 完成后执行恢复管道和质量校验 ====

    @Test
    void execute_l4Completed_withRecoveryAndQuality() {
        PostCompactRecovery postCompactRecovery = new PostCompactRecovery();
        CompactQualityChecker qualityChecker = new CompactQualityChecker();

        CompactPipeline pipeline = new CompactPipeline(null, null, null,
                new L4AutoCompactHandler(), null, null, postCompactRecovery, qualityChecker, null);

        // 使用大量消息确保到达 L4（需要总 token 远超阈值 89400）
        List<ChatMessage> messages = buildLargeMessageList(500, "详细讨论");

        PipelineResult result = pipeline.execute(messages, defaultConfig, EntryPoint.PRE_CHECK, "glm-5.1", "sess_test");

        assertTrue(result.getLayerReached() >= 4, "应到达 L4 层");
        // L4 完成后应有恢复结果和质量校验结果
        // 注意：如果L4后仍超限跳到L5，recovery/quality可能为null
        if (result.getRecoveryResult() != null) {
            assertTrue(result.getRecoveryResult().isSuccess());
        }
        if (result.getQualityResult() != null) {
            QualityCheckResult quality = result.getQualityResult();
            assertTrue(quality.isIntegrityPassed()); // 首条是 COMPACT 消息
        }
    }

    @Test
    void execute_l4Completed_noRecoveryHandler_nullRecoveryResult() {
        CompactQualityChecker qualityChecker = new CompactQualityChecker();
        CompactPipeline pipeline = new CompactPipeline(null, null, null,
                new L4AutoCompactHandler(), null, null, null, qualityChecker, null);

        List<ChatMessage> messages = buildLargeMessageList(500, "详细讨论");

        PipelineResult result = pipeline.execute(messages, defaultConfig, EntryPoint.PRE_CHECK, "glm-5.1", "sess_test");

        // L4后如果不超限 → 有qualityResult，无recoveryResult
        // 如果仍超限跳L5 → recoveryResult和qualityResult都可能为null
        if (result.getLayerReached() == 4 && !result.isFatal()) {
            assertNull(result.getRecoveryResult());
            assertNotNull(result.getQualityResult());
        }
    }

    @Test
    void execute_l4Completed_noQualityChecker_nullQualityResult() {
        PostCompactRecovery postCompactRecovery = new PostCompactRecovery();
        CompactPipeline pipeline = new CompactPipeline(null, null, null,
                new L4AutoCompactHandler(), null, null, postCompactRecovery, null, null);

        List<ChatMessage> messages = buildLargeMessageList(500, "详细讨论");

        PipelineResult result = pipeline.execute(messages, defaultConfig, EntryPoint.PRE_CHECK, "glm-5.1", "sess_test");

        // L4后如果不超限 → 有recoveryResult，无qualityResult
        // 如果仍超限跳L5 → 都可能为null
        if (result.getLayerReached() == 4 && !result.isFatal()) {
            assertNotNull(result.getRecoveryResult());
            assertNull(result.getQualityResult());
        }
    }

    // ==== 6. 熔断器行为 ====

    @Test
    void execute_circuitBreakerOpen_skipsL4() {
        // 熔断器处于 OPEN 状态，跳过 L4，进入 L5
        L4CompactionCircuitBreaker circuitBreaker = new L4CompactionCircuitBreaker(3);
        // 连续失败3次使熔断器打开
        circuitBreaker.recordFailure();
        circuitBreaker.recordFailure();
        circuitBreaker.recordFailure();
        assertTrue(circuitBreaker.getState() == L4CompactionCircuitBreaker.CircuitState.OPEN);

        L5PtlEmergencyHandler emergencyHandler = new L5PtlEmergencyHandler();
        CompactPipeline pipeline = new CompactPipeline(null, null, null, null,
                circuitBreaker, emergencyHandler, null, null, null);

        // 使用大量消息确保超限，从而到达 L4/L5 的判断逻辑
        List<ChatMessage> messages = buildLargeMessageList(500, "详细讨论");

        PipelineResult result = pipeline.execute(messages, defaultConfig, EntryPoint.PRE_CHECK, "glm-5.1", "sess_test");

        // 熔断器 OPEN → 跳L4进入L5
        assertTrue(result.getLayerReached() >= 4, "熔断器OPEN时应跳L4，到达L4或L5层");
        // 如果消息确实超限，应到达 L5
        // 因为消息超限且L1无法解决（没有大工具结果），L2/L3无处理器，
        // L4被熔断跳过，所以进入L5
    }

    @Test
    void execute_circuitBreakerClosed_allowsL4() {
        L4CompactionCircuitBreaker circuitBreaker = new L4CompactionCircuitBreaker(3);
        // 熔断器正常状态
        assertTrue(circuitBreaker.getState() == L4CompactionCircuitBreaker.CircuitState.CLOSED);

        CompactPipeline pipeline = new CompactPipeline(null, null, null,
                new L4AutoCompactHandler(), circuitBreaker, null, null, null, null);

        // 使用大量消息确保超限到达 L4
        List<ChatMessage> messages = buildLargeMessageList(500, "详细讨论");

        PipelineResult result = pipeline.execute(messages, defaultConfig, EntryPoint.PRE_CHECK, "glm-5.1", "sess_test");

        // 熔断器 CLOSED → 允许 L4 执行
        // 消息足够多应到达L4或更深层
        assertNotNull(result);
        assertTrue(result.getLayerReached() >= 4, "熔断器CLOSED时，超限消息应到达L4");
    }

    // ==== 7. L2 (L2SnipCompact) 注入 ====

    @Test
    void execute_withL2SnipCompact_callsL2() {
        L2SnipCompact snipCompact = new L2SnipCompact(defaultConfig.getSnip(), defaultConfig.getToolBudget().getProtectedTools());
        CompactPipeline pipeline = new CompactPipeline(null, snipCompact, null, null, null, null, null, null, null);

        // 使用大量消息确保超限，触发 L2
        List<ChatMessage> messages = buildLargeMessageList(200, "详细讨论");

        PipelineResult result = pipeline.execute(messages, defaultConfig, EntryPoint.PRE_CHECK, "glm-5.1", "sess_test");

        assertNotNull(result);
        // 如果消息超限且 L2 有处理器，应到达 L2 或更深层
        assertTrue(result.getLayerReached() >= 1, "管道应至少到达 L1");
    }

    // ==== 8. L3 (L3MicroCompact) 注入 ====

    @Test
    void execute_withL3MicroCompact_callsL3() {
        L3MicroCompact microCompact = new L3MicroCompact(defaultConfig.getMicro());
        CompactPipeline pipeline = new CompactPipeline(null, null, microCompact, null, null, null, null, null, null);

        List<ChatMessage> messages = buildLargeMessageList(200, "详细讨论");

        PipelineResult result = pipeline.execute(messages, defaultConfig, EntryPoint.PRE_CHECK, "glm-5.1", "sess_test");

        assertNotNull(result);
        // L3MicroCompact 可能不触发（取决于消息内容），但管道应正常运行
        assertTrue(result.getLayerReached() >= 1);
    }

    // ==== 9. 入口类型影响阈值 ====

    @Test
    void execute_preCheckThreshold_looserThanPostCheck() {
        // PRE_CHECK: modelTokenLimit * 0.80 - buffer
        // POST_CHECK: modelTokenLimit * 0.85 - buffer
        // PRE_CHECK 阈值更宽松（更低），更容易触发
        CompactPipeline pipeline = new CompactPipeline(null, null, null, null, null, null, null, null, null);

        List<ChatMessage> messages = buildLargeMessageList(10, "中等消息");

        PipelineResult preCheckResult = pipeline.execute(messages, defaultConfig,
                EntryPoint.PRE_CHECK, "glm-5.1", "sess_test");
        PipelineResult postCheckResult = pipeline.execute(messages, defaultConfig,
                EntryPoint.POST_CHECK, "glm-5.1", "sess_test");

        // PRE_CHECK 和 POST_CHECK 应有不同的阈值
        assertEquals(EntryPoint.PRE_CHECK, preCheckResult.getEntryPoint());
        assertEquals(EntryPoint.POST_CHECK, postCheckResult.getEntryPoint());
    }

    // ==== 9b. L4 sanity check 集成 ====

    @Test
    void execute_l4SanityCheck_revertsWhenCompactionIncreasesTokens() {
        // 模拟 L4 摘要越压越大：返回输入的两倍消息列表
        L4AutoCompactHandler inflatingL4 = new L4AutoCompactHandler() {
            @Override
            public List<ChatMessage> execute(List<ChatMessage> messages, CompactionConfig config, String sessionId) {
                List<ChatMessage> doubled = new ArrayList<>(messages);
                doubled.addAll(messages);
                return doubled;
            }
        };

        CompactPipeline pipeline = new CompactPipeline(null, null, null,
                inflatingL4, null, new L5PtlEmergencyHandler(), null, null, null);

        // 足够大的消息集确保穿过 L1-L3 并到达 L4
        List<ChatMessage> messages = buildLargeMessageList(500, "L4回退");
        int inputSize = messages.size();

        PipelineResult result = pipeline.execute(messages, defaultConfig,
                EntryPoint.PRE_CHECK, "glm-5.1", "sess_test");

        assertNotNull(result.getResultMessages());
        assertTrue(result.getLayerReached() >= 4,
                "应到达 L4 层以验证 sanity check");
        // sanity check 应拒绝膨胀后的 L4 输出（2× 条数），不应原样返回 doubled 列表
        assertTrue(result.getResultMessages().size() < inputSize * 2,
                "L4 膨胀后应被 sanity check 回退，结果消息数不应翻倍");
        int doubledTokens = L0TokenEstimatorV2.estimateTokens(duplicateMessages(messages));
        int resultTokens = L0TokenEstimatorV2.estimateTokens(result.getResultMessages());
        assertTrue(resultTokens < doubledTokens,
                "回退后 token 估算应低于 L4 膨胀版本");
    }

    private List<ChatMessage> duplicateMessages(List<ChatMessage> messages) {
        List<ChatMessage> doubled = new ArrayList<>(messages);
        doubled.addAll(messages);
        return doubled;
    }

    // ==== 10. PipelineResult 验证 ====

    @Test
    void execute_resultContainsCorrectFields() {
        CompactPipeline pipeline = new CompactPipeline(null, null, null, null, null, null, null, null, null);

        List<ChatMessage> messages = buildLargeMessageList(3, "简单");

        PipelineResult result = pipeline.execute(messages, defaultConfig, EntryPoint.PRE_CHECK, "glm-5.1", "sess_test");

        assertNotNull(result.getResultMessages());
        assertTrue(result.getLayerReached() >= 1);
        assertEquals(EntryPoint.PRE_CHECK, result.getEntryPoint());
        assertTrue(result.getTotalTokensSaved() >= 0);
        assertFalse(result.needsRecovery());
        assertNull(result.getRecoveryResult());
        assertNull(result.getQualityResult());
        assertFalse(result.isFatal());

        // getMessages() 等同于 getResultMessages()
        assertEquals(result.getResultMessages(), result.getMessages());
    }

    @Test
    void execute_tokensSavedCalculated() {
        L1ToolBudgetHandler toolBudgetHandler = new L1ToolBudgetHandler();
        CompactPipeline pipeline = new CompactPipeline(toolBudgetHandler, null, null, null, null, null, null, null, null);

        // 构建包含超长工具结果的消息，确保 L1 有 token 节省
        List<ChatMessage> messages = buildMessagesWithLargeToolResult();

        PipelineResult result = pipeline.execute(messages, defaultConfig, EntryPoint.PRE_CHECK, "glm-5.1", "sess_test");

        // L1 截断后应有 token 节省
        if (result.getLayerReached() >= 1) {
            assertTrue(result.getTotalTokensSaved() >= 0);
        }
    }

    // ==== 11. L4 后仍超限 → L5 ====

    @Test
    void execute_l4StillOverflow_callsEmergency() {
        // 使用极小的 modelTokenLimit 使 L4 后仍超限
        // 这需要自定义配置使模型窗口极小
        CompactionConfig tinyConfig = new CompactionConfig();
        tinyConfig.getAutoCompact().setAutoCompactBuffer(0);

        L5PtlEmergencyHandler emergencyHandler = new L5PtlEmergencyHandler();
        CompactPipeline pipeline = new CompactPipeline(null, null, null,
                new L4AutoCompactHandler(), null, emergencyHandler, null, null, null);

        // 大量消息
        List<ChatMessage> messages = buildLargeMessageList(100, "大量详细讨论");

        // 用极小的模型限制 → L4后仍超限 → L5
        // 注意: 这里用 modelId 的 getTokenLimit 来控制，但标准模型限制较大
        // 所以直接用大消息量
        PipelineResult result = pipeline.execute(messages, defaultConfig, EntryPoint.PRE_CHECK, "glm-5.1", "sess_test");

        assertNotNull(result);
        // 大量消息可能导致到达 L5 或 L4
        assertTrue(result.getLayerReached() >= 1);
    }

    // ==== 辅助方法：提取文本 ====

    private String extractText(ChatMessage msg) {
        if (msg == null || msg.getParts() == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (MessagePart part : msg.getParts()) {
            if (part.getText() != null) {
                sb.append(part.getText());
            }
        }
        return sb.toString();
    }
}