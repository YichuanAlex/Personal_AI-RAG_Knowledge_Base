package com.winning.ihs.agentrt.chat.compact;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.core.config.CompactionConfig;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MsgPartType;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

/**
 * L5 紧急降级处理器 — 不消耗 LLM，仅做消息裁剪与折叠。
 * <p>
 * 触发条件：L4 熔断器打开或入口 C（PTL 错误直接跳入）。
 * <p>
 * 处理逻辑：
 *   1. 首次进入：折叠长文本块 (> foldThresholdChars 5000) → "[已折叠: 原文 N 字符]"
 *   2. 保留最近 keepEmergency (5) 条消息
 *   3. 对更旧的消息，按时间排序丢弃
 *   4. PTL 重试循环：
 *      - 每次重试丢弃最旧 ptlRetryDiscardRatio (20%) 的消息
 *      - 重试最多 ptlMaxRetries (3) 次
 *      - 如果重试后仍超限 → FATAL (返回 isFatal=true)
 *      - 如果重试后不再超限 → ok
 */
public class L5PtlEmergencyHandler {

    private static final Logger log = LoggerFactory.getLogger(L5PtlEmergencyHandler.class);

    /** 折叠替换文本模板 */
    private static final String FOLD_TEMPLATE = "[已折叠: 原文 %d 字符]";

    /**
     * 紧急降级核心方法 — 处理 PTL 错误后的应急压缩。
     *
     * @param messages        原始消息列表
     * @param config          L5 紧急降级配置
     * @param modelTokenLimit 模型的 token 上限
     * @return 紧急降级结果（含是否 FATAL、重试次数、到达层数）
     */
    public L5EmergencyResult handle(List<ChatMessage> messages,
                                  CompactionConfig.EmergencyConfig config,
                                  int modelTokenLimit) {
        log.info("[L5] 紧急降级触发, 消息数={}, modelTokenLimit={}", messages.size(), modelTokenLimit);

        // 第一步：折叠长文本块
        List<ChatMessage> folded = foldLargeBlocks(messages, config.getFoldThresholdChars());

        // 第二步：保留最近 keepEmergency 条消息
        List<ChatMessage> kept = keepRecent(folded, config.getKeepEmergency());

        // 检查是否仍超限
        int estimatedTokens = L0TokenEstimatorV2.estimateTokens(kept);
        if (estimatedTokens <= modelTokenLimit) {
            log.info("[L5] 折叠+保留后不再超限, tokens={}, limit={}", estimatedTokens, modelTokenLimit);
            return L5EmergencyResult.ok(kept, 0);
        }

        // 第三步：PTL 重试循环 — 每次丢弃最旧 ptlRetryDiscardRatio 比例的消息
        List<ChatMessage> current = kept;
        int maxRetries = config.getPtlMaxRetries();
        double discardRatio = config.getPtlRetryDiscardRatio();

        for (int retry = 1; retry <= maxRetries; retry++) {
            int discardCount = (int) Math.ceil(current.size() * discardRatio);
            if (discardCount <= 0) discardCount = 1;
            if (discardCount >= current.size()) discardCount = current.size() - 1;

            int keepStart = discardCount;
            if (keepStart < 0 || keepStart >= current.size()) {
                log.warn("[L5-PTL] 重试第{}次: 无消息可保留, 返回 FATAL", retry);
                List<ChatMessage> onlySystem = filterSystemMessages(messages);
                return L5EmergencyResult.fatal(onlySystem, retry);
            }

            current = new ArrayList<>(current.subList(keepStart, current.size()));
            estimatedTokens = L0TokenEstimatorV2.estimateTokens(current);

            log.info("[L5-PTL] 重试第{}次: 丢弃{}条(共{}条), 剩余消息={}, tokens={}, limit={}",
                    retry, discardCount, current.size() + discardCount, current.size(),
                    estimatedTokens, modelTokenLimit);

            if (estimatedTokens <= modelTokenLimit) {
                log.info("[L5-PTL] 重试第{}次后不再超限, 返回 ok", retry);
                return L5EmergencyResult.ok(current, retry);
            }
        }

        // maxRetries 次后仍超限 → FATAL
        log.warn("[L5-PTL] {}次重试后仍超限, 返回 FATAL", maxRetries);
        return L5EmergencyResult.fatal(current, maxRetries);
    }

    /**
     * 折叠消息中 > threshold 字符的文本块。
     */
    private List<ChatMessage> foldLargeBlocks(List<ChatMessage> messages, int threshold) {
        List<ChatMessage> result = new ArrayList<>(messages.size());
        for (ChatMessage msg : messages) {
            if (msg.getParts() == null) { result.add(msg); continue; }

            List<MessagePart> newParts = new ArrayList<>(msg.getParts().size());
            boolean foldedAny = false;
            for (MessagePart part : msg.getParts()) {
                if (part.getType() == MsgPartType.TEXT
                        && part.getText() != null
                        && part.getText().length() > threshold) {
                    String foldedText = String.format(FOLD_TEMPLATE, part.getText().length());
                    MessagePart foldedPart = MessagePart.builder()
                            .type(MsgPartType.TEXT)
                            .id(part.getId())
                            .sessionID(part.getSessionID())
                            .messageID(part.getMessageID())
                            .text(foldedText)
                            .synthetic(true)
                            .build();
                    newParts.add(foldedPart);
                    foldedAny = true;
                    log.debug("[L5] 折叠文本块: msgId={}, partId={}, 原长度={}",
                            msg.getInfo().getId(), part.getId(), part.getText().length());
                } else {
                    newParts.add(part);
                }
            }
            if (foldedAny) {
                result.add(new ChatMessage(msg.getInfo(), newParts));
            } else {
                result.add(msg);
            }
        }
        return result;
    }

    /**
     * 保留最近 N 条消息（包括所有 system 消息）。
     */
    private List<ChatMessage> keepRecent(List<ChatMessage> messages, int keepCount) {
        List<ChatMessage> systemMessages = new ArrayList<>();
        List<ChatMessage> nonSystemMessages = new ArrayList<>();
        for (ChatMessage msg : messages) {
            if (msg.getInfo() != null && msg.getInfo().getType() == MessageInfo.MessageType.SYSTEM) {
                systemMessages.add(msg);
            } else {
                nonSystemMessages.add(msg);
            }
        }
        int startIdx = Math.max(0, nonSystemMessages.size() - keepCount);
        List<ChatMessage> recent = new ArrayList<>(nonSystemMessages.subList(startIdx, nonSystemMessages.size()));
        List<ChatMessage> result = new ArrayList<>(systemMessages.size() + recent.size());
        result.addAll(systemMessages);
        result.addAll(recent);
        return result;
    }

    /**
     * 从原始消息列表中提取所有 system 消息。
     */
    private List<ChatMessage> filterSystemMessages(List<ChatMessage> messages) {
        List<ChatMessage> systemMessages = new ArrayList<>();
        for (ChatMessage msg : messages) {
            if (msg.getInfo() != null && msg.getInfo().getType() == MessageInfo.MessageType.SYSTEM) {
                systemMessages.add(msg);
            }
        }
        return systemMessages;
    }
}