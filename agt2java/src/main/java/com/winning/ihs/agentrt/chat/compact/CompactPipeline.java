package com.winning.ihs.agentrt.chat.compact;

import com.winning.ihs.agentrt.core.config.CompactionConfig;
import com.winning.ihs.agentrt.msg.core.ChatMessage;

import java.util.ArrayList;
import java.util.List;

/**
    * 五层压缩管道编排器 — 串联 L1→L2→L3→L4→L5，根据入口类型决定执行路径
    * <p>
    * 五层压缩：
    * L1 (ToolBudget) — 工具结果超限截断
    * L2 (SnipCompact) — 逐条截断
    * L3 (MicroCompact) — 微压缩
    * L4 (AutoCompact) — 熔断器检查后摘要压缩
    * L5 (PtlEmergency) — 紧急降级
    * <p>
    * 三个入口：
    * PRE_CHECK (入口A): Turn开始前，preCheckRatio=80%
    * POST_CHECK (入口B): Turn完成后，postCheckRatio=85%
    * PTL_ERROR (入口C): PTL错误，直接跳到L5
    * <p>
    * L4完成后执行恢复管道 + 质量校验
 */
public class CompactPipeline {

    private final L1ToolBudgetHandler toolBudgetHandler;
    private final L2SnipCompact snipCompact;
    private final L3MicroCompact microCompact;
    private final L4AutoCompactHandler autoCompactHandler;
    private final L4CompactionCircuitBreaker circuitBreaker;
    private final L5PtlEmergencyHandler emergencyHandler;
    private final PostCompactRecovery postCompactRecovery;
    private final CompactQualityChecker qualityChecker;
    private final OverflowDetector overflowDetector;

    /**
        * 全参数构造器。各层处理器可为 null，管道会跳过对应层级
     */
    public CompactPipeline(L1ToolBudgetHandler toolBudgetHandler,
                           L2SnipCompact snipCompact,
                           L3MicroCompact microCompact,
                           L4AutoCompactHandler autoCompactHandler,
                           L4CompactionCircuitBreaker circuitBreaker,
                           L5PtlEmergencyHandler emergencyHandler,
                           PostCompactRecovery postCompactRecovery,
                           CompactQualityChecker qualityChecker,
                           OverflowDetector overflowDetector) {
        this.toolBudgetHandler = toolBudgetHandler;
        this.snipCompact = snipCompact;
        this.microCompact = microCompact;
        this.autoCompactHandler = autoCompactHandler;
        this.circuitBreaker = circuitBreaker;
        this.emergencyHandler = emergencyHandler;
        this.postCompactRecovery = postCompactRecovery;
        this.qualityChecker = qualityChecker;
        this.overflowDetector = overflowDetector != null ? overflowDetector : new OverflowDetector();
    }

    /**
        * 执行压缩管道，根据入口类型选择路径
     */
    public PipelineResult execute(List<ChatMessage> messages, CompactionConfig config,
                                  EntryPoint entryPoint, String modelId, String sessionId) {
        if (messages == null) { messages = new ArrayList<>(); }
        if (config == null) { config = new CompactionConfig(); }
        if (entryPoint == null) { entryPoint = EntryPoint.PRE_CHECK; }

        int modelTokenLimit = L0TokenEstimatorV2.getModelTokenLimit(modelId);
        int autoCompactBuffer = config.getAutoCompact().getAutoCompactBuffer();
        int threshold = overflowDetector.calculateThreshold(modelTokenLimit, entryPoint, config);
        int originalTokens = overflowDetector.estimateTokens(messages);

        // 入口C: 直接跳到L5
        if (entryPoint == EntryPoint.PTL_ERROR) {
            return executeEmergency(messages, config, entryPoint,
                    originalTokens, threshold, modelTokenLimit, 0);
        }

        // 入口A/B: 从L1开始逐层执行
        List<ChatMessage> current = messages;
        int layerReached = 0;
        int totalTokensSaved = 0;

        // L1 (ToolBudget)
        if (toolBudgetHandler != null) { current = toolBudgetHandler.execute(current, config); }
        layerReached = 1;
        totalTokensSaved = originalTokens - L0TokenEstimatorV2.estimateTokens(current);
        if (!overflowDetector.isOverflow(current, threshold)) {
            return buildResult(current, layerReached, entryPoint, totalTokensSaved, false, null, null);
        }

        // L2 (SnipCompact)
        if (snipCompact != null) {
            int tokens = L0TokenEstimatorV2.estimateTokens(current);
            current = snipCompact.compact(current, tokens, modelTokenLimit).getCompactedMessages();
        }
        layerReached = 2;
        totalTokensSaved = originalTokens - L0TokenEstimatorV2.estimateTokens(current);
        if (!overflowDetector.isOverflow(current, threshold)) {
            return buildResult(current, layerReached, entryPoint, totalTokensSaved, false, null, null);
        }

        // L3 (MicroCompact)
        if (microCompact != null) {
            int tokens = L0TokenEstimatorV2.estimateTokens(current);
            current = microCompact.compact(current, tokens, modelTokenLimit).getMessages();
        }
        layerReached = 3;
        totalTokensSaved = originalTokens - L0TokenEstimatorV2.estimateTokens(current);
        if (!overflowDetector.isOverflow(current, threshold)) {
            return buildResult(current, layerReached, entryPoint, totalTokensSaved, false, null, null);
        }

        // L4 (AutoCompact): 熔断器检查
        if (isCircuitOpen()) {
            return executeEmergency(current, config, entryPoint,
                    modelTokenLimit, originalTokens, threshold, layerReached);
        }

        // L4: 执行摘要
        if (autoCompactHandler != null) { current = autoCompactHandler.execute(current, config, sessionId); }
        layerReached = 4;
        totalTokensSaved = originalTokens - L0TokenEstimatorV2.estimateTokens(current);

        if (!overflowDetector.isOverflow(current, threshold)) {
            RecoveryResult rr = executeRecovery(current, config);
            QualityCheckResult qr = executeQualityCheck(messages, current, config,
                    modelTokenLimit, autoCompactBuffer);
            boolean needsRecovery = rr != null && rr.isSuccess() && !rr.getRecoveryBlock().isEmpty();
            return buildResult(current, layerReached, entryPoint, totalTokensSaved, needsRecovery, rr, qr);
        }

        // L4后仍超限，跳L5
        return executeEmergency(current, config, entryPoint,
                modelTokenLimit, originalTokens, threshold, layerReached);
    }

    // ===== L5 紧急降级 =====

    /**
        * L5 紧急降级（入口C 或 L4后仍超限）
     */
    private PipelineResult executeEmergency(List<ChatMessage> messages,
                                            CompactionConfig config, EntryPoint entryPoint,
                                            int modelTokenLimit, int originalTokens,
                                            int threshold, int fallbackLayer) {
        if (emergencyHandler != null) {
            L5EmergencyResult er = emergencyHandler.handle(messages, config.getEmergency(), modelTokenLimit);
            int saved = originalTokens - L0TokenEstimatorV2.estimateTokens(er.getMessages());
            return new PipelineResult(er.getMessages(), 5, entryPoint, saved, false, null, null, er.isFatal());
        }
        return new PipelineResult(messages, fallbackLayer > 0 ? fallbackLayer : 5, entryPoint,
                0, false, null, null, true);
    }

    // ===== 恢复和质量校验 =====

    private RecoveryResult executeRecovery(List<ChatMessage> compacted, CompactionConfig config) {
        if (postCompactRecovery != null) {
            return postCompactRecovery.recover(new RecoveryContext(), config.getRecovery(), compacted);
        }
        return null;
    }

    private QualityCheckResult executeQualityCheck(List<ChatMessage> original,
                                                   List<ChatMessage> compacted,
                                                   CompactionConfig config,
                                                   int modelTokenLimit, int autoCompactBuffer) {
        if (qualityChecker != null) {
            return qualityChecker.check(original, compacted, config.getQuality(),
                    modelTokenLimit, autoCompactBuffer);
        }
        return null;
    }

    // ===== 辅助方法 =====

    private PipelineResult buildResult(List<ChatMessage> messages, int layerReached,
                                       EntryPoint entryPoint, int tokensSaved,
                                       boolean needsRecovery, RecoveryResult rr,
                                       QualityCheckResult qr) {
        return new PipelineResult(messages, layerReached, entryPoint,
                tokensSaved, needsRecovery, rr, qr, false);
    }

    private boolean isCircuitOpen() {
        return circuitBreaker != null
                && circuitBreaker.getState() == L4CompactionCircuitBreaker.CircuitState.OPEN;
    }
}