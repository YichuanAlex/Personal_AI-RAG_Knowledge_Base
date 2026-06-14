package com.winning.ihs.agentrt.chat.compact;

import com.winning.ihs.agentrt.core.config.CompactionConfig;
import com.winning.ihs.agentrt.msg.core.ChatMessage;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

/**
 * 五层压缩管道编排器 — 串联 L1→L2→L3→L4→L5，根据入口类型决定执行路径。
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
 * L4完成后执行恢复管道 + 质量校验。
 */
public class CompactPipeline {

    private static final Logger log = LoggerFactory.getLogger(CompactPipeline.class);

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
     * 全参数构造器。各层处理器可为 null，管道会跳过对应层级。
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
     * 执行压缩管道，根据入口类型选择路径。
     * 所有返回路径统一做 USER 消息保底（深层压缩可能删除全部 USER 消息，
     * 导致主循环 scanMessageState 找不到 lastUser 而中断）。
     */
    public PipelineResult execute(List<ChatMessage> messages, CompactionConfig config,
                                  EntryPoint entryPoint, String modelId, String sessionId) {
        return execute(messages, config, entryPoint, modelId, sessionId, null);
    }

    /**
     * 带 RecoveryContext 的执行入口 — 恢复管线需要文件/Skill/Plan 等上下文时使用。
     *
     * @param recoveryContext 恢复上下文（可为 null，此时使用空上下文）
     */
    public PipelineResult execute(List<ChatMessage> messages, CompactionConfig config,
                                  EntryPoint entryPoint, String modelId, String sessionId,
                                  RecoveryContext recoveryContext) {
        if (messages == null) { messages = new ArrayList<>(); }
        PipelineResult result = doExecute(messages, config, entryPoint, modelId, sessionId, recoveryContext);
        return ensureUserMessagePreserved(result, messages, config);
    }

    private PipelineResult doExecute(List<ChatMessage> messages, CompactionConfig config,
                                     EntryPoint entryPoint, String modelId, String sessionId,
                                     RecoveryContext recoveryContext) {
        if (config == null) { config = new CompactionConfig(); }
        if (entryPoint == null) { entryPoint = EntryPoint.PRE_CHECK; }

        int modelTokenLimit = L0TokenEstimatorV2.getModelTokenLimit(modelId);
        int autoCompactBuffer = config.getAutoCompact().getAutoCompactBuffer();
        int threshold = overflowDetector.calculateThreshold(modelTokenLimit, entryPoint, config);
        // 节省量统计用含安全系数的 L0 估算，与层间 token 对比口径一致
        int originalTokens = L0TokenEstimatorV2.estimateTokens(messages);

        // 入口C: 直接跳到L5
        if (entryPoint == EntryPoint.PTL_ERROR) {
            // 注意实参顺序须与 executeEmergency 形参 (modelTokenLimit, originalTokens, threshold, fallbackLayer) 对齐，
            // 否则 L5 会把"压缩前 token 估算值"误当模型上限，导致紧急降级判定失真。
            return executeEmergency(messages, config, entryPoint,
                    modelTokenLimit, originalTokens, threshold, 0);
        }

        // 入口A/B: 从L1开始逐层执行
        List<ChatMessage> current = messages;
        int layerReached = 0;
        int totalTokensSaved = 0;

        // L1 (ToolBudget)
        if (toolBudgetHandler != null) {
            current = toolBudgetHandler.execute(current, config, modelTokenLimit);
        }
        layerReached = 1;
        totalTokensSaved = originalTokens - L0TokenEstimatorV2.estimateTokens(current);
        if (!overflowDetector.isOverflow(current, threshold)) {
            return buildResult(current, layerReached, entryPoint, totalTokensSaved, false, null, null);
        }

        // L2 (SnipCompact)
        L2SnipCompact.L2SnipResult l2Result = null;
        if (snipCompact != null) {
            int tokens = L0TokenEstimatorV2.estimateTokens(current);
            l2Result = snipCompact.compact(current, tokens, modelTokenLimit);
            current = l2Result.getCompactedMessages();
        }
        layerReached = 2;
        totalTokensSaved = originalTokens - L0TokenEstimatorV2.estimateTokens(current);
        if (!overflowDetector.isOverflow(current, threshold)) {
            return buildResult(current, layerReached, entryPoint, totalTokensSaved, false, null, null);
        }

        // L3 (MicroCompact)：L2 已裁剪时仅时间触发，避免重复处理
        if (microCompact != null) {
            int tokens = L0TokenEstimatorV2.estimateTokens(current);
            boolean l2Snipped = l2Result != null && l2Result.getSnippedCount() > 0;
            current = microCompact.compact(current, tokens, modelTokenLimit, l2Snipped).getMessages();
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
        if (autoCompactHandler != null) {
            List<ChatMessage> beforeL4 = current;
            int tokensBeforeL4 = L0TokenEstimatorV2.estimateTokens(beforeL4);
            current = autoCompactHandler.execute(current, config, sessionId);
            // sanity check: 摘要后 token 不降反升（如规则摘要拼接膨胀）则丢弃 L4 结果，
            // 回退到 L3 输出，由后续溢出判定决定是否进入 L5
            int tokensAfterL4 = L0TokenEstimatorV2.estimateTokens(current);
            if (tokensAfterL4 >= tokensBeforeL4) {
                current = beforeL4;
            }
        }
        layerReached = 4;
        totalTokensSaved = originalTokens - L0TokenEstimatorV2.estimateTokens(current);

        if (!overflowDetector.isOverflow(current, threshold)) {
            RecoveryResult rr = executeRecovery(current, config, recoveryContext);
            // 恢复管道注入的恢复消息已在 recoveredMessages 中
            if (rr != null && rr.isSuccess() && !rr.getRecoveryBlock().isEmpty()) {
                current = rr.getRecoveredMessages();
            }
            QualityCheckResult qr = executeQualityCheck(messages, current, config,
                    modelTokenLimit, autoCompactBuffer);
            // 质量失败不回滚（L3 输出仍超限，回滚会陷入溢出循环），仅告警供观测
            if (qr != null && !qr.isPassed()) {
                log.warn("[Pipeline] L4 质量校验未通过(关键词覆盖={}): 结果仍采用，建议人工复核",
                        String.format("%.1f%%", qr.getCoverageRatio() * 100));
            }
            boolean needsRecovery = rr != null && rr.isSuccess() && !rr.getRecoveryBlock().isEmpty();
            return buildResult(current, layerReached, entryPoint, totalTokensSaved, needsRecovery, rr, qr);
        }

        // L4后仍超限，跳L5
        return executeEmergency(current, config, entryPoint,
                modelTokenLimit, originalTokens, threshold, layerReached);
    }

    // ===== L5 紧急降级 =====

    /**
     * L5 紧急降级（入口C 或 L4后仍超限）。
     */
    private PipelineResult executeEmergency(List<ChatMessage> messages,
                                            CompactionConfig config, EntryPoint entryPoint,
                                            int modelTokenLimit, int originalTokens,
                                            int threshold, int fallbackLayer) {
        if (emergencyHandler != null) {
            // L5 优先用溢出阈值（含 buffer）；阈值异常（≤0，如单测极低 ratio）时回退 modelTokenLimit
            int l5Limit = threshold > 0 ? threshold : modelTokenLimit;
            L5EmergencyResult er = emergencyHandler.handle(messages, config.getEmergency(), l5Limit);
            int saved = originalTokens - L0TokenEstimatorV2.estimateTokens(er.getMessages());
            return new PipelineResult(er.getMessages(), 5, entryPoint, saved, false, null, null, er.isFatal());
        }
        return new PipelineResult(messages, fallbackLayer > 0 ? fallbackLayer : 5, entryPoint,
                0, false, null, null, true);
    }

    // ===== 恢复和质量校验 =====

    private RecoveryResult executeRecovery(List<ChatMessage> compacted, CompactionConfig config,
                                           RecoveryContext recoveryContext) {
        if (postCompactRecovery != null) {
            return postCompactRecovery.recover(
                    recoveryContext != null ? recoveryContext : new RecoveryContext(),
                    config.getRecovery(), compacted);
        }
        return null;
    }

    private QualityCheckResult executeQualityCheck(List<ChatMessage> original,
                                                   List<ChatMessage> compacted,
                                                   CompactionConfig config,
                                                   int modelTokenLimit, int autoCompactBuffer) {
        if (qualityChecker != null) {
            return qualityChecker.check(original, compacted, config.getQuality(),
                    modelTokenLimit, autoCompactBuffer,
                    config.getAutoCompact().getTailProtection());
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
        if (circuitBreaker == null) {
            return false;
        }
        // OPEN → HALF_OPEN 试探：跳过本次 L4 进入 L5，下次 HALF_OPEN 将允许 L4 执行
        boolean wasOpen = circuitBreaker.getState() == L4CompactionCircuitBreaker.CircuitState.OPEN;
        if (wasOpen) {
            circuitBreaker.allow(); // 触发 OPEN → HALF_OPEN 状态转换
            log.warn("[Pipeline] 熔断器 OPEN，跳过 L4 进入 L5（下次将 HALF_OPEN 试探）");
        }
        return wasOpen;
    }

    /**
     * USER 消息保底：管道输出若无 USER 消息，从原始列表恢复最后一条追加到末尾。
     * 原先位于 CompactBridge，下沉至此使任何调用方都有保底（评估 F8）。
     */
    private PipelineResult ensureUserMessagePreserved(PipelineResult result, List<ChatMessage> original,
                                                      CompactionConfig config) {
        if (result == null || result.getResultMessages() == null) {
            return result;
        }
        boolean hasUser = result.getResultMessages().stream()
                .anyMatch(CompactFoldUtil::isUserMessage);
        if (hasUser) {
            return result;
        }
        ChatMessage lastUser = null;
        for (int i = original.size() - 1; i >= 0; i--) {
            if (CompactFoldUtil.isUserMessage(original.get(i))) {
                lastUser = original.get(i);
                break;
            }
        }
        if (lastUser == null) {
            return result;
        }
        CompactionConfig.EmergencyConfig emergency = config != null
                ? config.getEmergency() : new CompactionConfig.EmergencyConfig();
        ChatMessage preserved = CompactFoldUtil.foldUserMessageIfNeeded(
                lastUser,
                emergency.getFoldThresholdChars(),
                L5PtlEmergencyHandler.FOLD_KEEP_HEAD,
                L5PtlEmergencyHandler.FOLD_KEEP_TAIL);
        log.warn("[Pipeline] 输出无 USER 消息，从原始列表恢复最后一条 USER 消息（必要时 head/tail 折叠）");
        List<ChatMessage> fixed = new ArrayList<>(result.getResultMessages());
        fixed.add(preserved);
        return new PipelineResult(fixed, result.getLayerReached(), result.getEntryPoint(),
                result.getTotalTokensSaved(), result.needsRecovery(),
                result.getRecoveryResult(), result.getQualityResult(), result.isFatal());
    }
}