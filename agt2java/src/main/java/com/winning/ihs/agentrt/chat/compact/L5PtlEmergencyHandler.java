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

    /** 折叠时保留的头部字符数（保事实，见保真度评估：纯占位折叠导致 QA 保真率 0%） */
    private static final int FOLD_KEEP_HEAD = 400;

    /** 折叠时保留的尾部字符数 */
    private static final int FOLD_KEEP_TAIL = 200;

    /**
     * 紧急降级核心方法 — 处理 PTL 错误后的应急压缩。
     *
     * @param messages        原始消息列表
     * @param config          L5 紧急降级配置
     * @param tokenThreshold 溢出阈值（modelLimit×ratio − buffer），压缩后 token 须低于此值才算恢复
     * @return 紧急降级结果（含是否 FATAL、重试次数、到达层数）
     */
    public L5EmergencyResult handle(List<ChatMessage> messages,
                                  CompactionConfig.EmergencyConfig config,
                                  int tokenThreshold) {
        log.info("[L5] 紧急降级触发, 消息数={}, tokenThreshold={}", messages.size(), tokenThreshold);

        // 第一步：折叠长文本块
        List<ChatMessage> folded = foldLargeBlocks(messages, config.getFoldThresholdChars());

        // 第二步：保留最近 keepEmergency 条消息
        List<ChatMessage> kept = keepRecent(folded, config.getKeepEmergency());

        // 检查是否仍超限
        int estimatedTokens = L0TokenEstimatorV2.estimateTokens(kept);
        if (estimatedTokens <= tokenThreshold) {
            log.info("[L5] 折叠+保留后不再超限, tokens={}, threshold={}", estimatedTokens, tokenThreshold);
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
                    estimatedTokens, tokenThreshold);

            if (estimatedTokens <= tokenThreshold) {
                log.info("[L5-PTL] 重试第{}次后不再超限, 返回 ok", retry);
                return L5EmergencyResult.ok(current, retry);
            }
        }

        // maxRetries 次后仍超限 → FATAL
        log.warn("[L5-PTL] {}次重试后仍超限, 返回 FATAL", maxRetries);
        return L5EmergencyResult.fatal(current, maxRetries);
    }

    /**
     * 折叠消息中 > threshold 字符的大块内容（TEXT 与 TOOL 输出）。
     * <p>
     * 保留 head/tail 片段而非纯占位替换：保真度评估表明纯占位折叠会让
     * 压缩后上下文的 QA 保真率降为 0%；TOOL 输出此前不折叠，导致工具型
     * 溢出在 L5 只能靠丢弃消息自救（管道优化.md F2/F3）。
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
                    MessagePart foldedPart = MessagePart.builder()
                            .type(MsgPartType.TEXT)
                            .id(part.getId())
                            .sessionID(part.getSessionID())
                            .messageID(part.getMessageID())
                            .text(foldWithHeadTail(part.getText()))
                            .synthetic(true)
                            .build();
                    newParts.add(foldedPart);
                    foldedAny = true;
                    log.debug("[L5] 折叠文本块: msgId={}, partId={}, 原长度={}",
                            msg.getInfo().getId(), part.getId(), part.getText().length());
                } else if (part.getType() == MsgPartType.TOOL
                        && part.getState() != null
                        && part.getState().getOutput() != null
                        && part.getState().getOutput().length() > threshold) {
                    String output = part.getState().getOutput();
                    MessagePart foldedPart = MessagePart.builder()
                            .type(MsgPartType.TEXT)
                            .id(part.getId())
                            .sessionID(part.getSessionID())
                            .messageID(part.getMessageID())
                            .text("[工具 " + (part.getTool() != null ? part.getTool() : "unknown")
                                    + " 输出] " + foldWithHeadTail(output))
                            .synthetic(true)
                            .build();
                    newParts.add(foldedPart);
                    foldedAny = true;
                    log.debug("[L5] 折叠工具输出: msgId={}, partId={}, tool={}, 原长度={}",
                            msg.getInfo().getId(), part.getId(), part.getTool(), output.length());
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
     * 折叠为 head + 标记 + tail，保留首尾关键事实。
     */
    private String foldWithHeadTail(String content) {
        String marker = String.format(FOLD_TEMPLATE, content.length());
        if (content.length() <= FOLD_KEEP_HEAD + FOLD_KEEP_TAIL) {
            return marker;
        }
        String head = content.substring(0, FOLD_KEEP_HEAD);
        String tail = content.substring(content.length() - FOLD_KEEP_TAIL);
        return head + "\n" + marker + "\n" + tail;
    }

    /** 丢弃段摘要中每条消息保留的首部字符数 */
    private static final int DIGEST_CHARS_PER_MSG = 120;

    /**
     * 保留最近 N 条消息（包括所有 system 消息）。
     * <p>
     * 丢弃旧消息前生成一条"丢弃段摘要"（每条被丢消息首部 120 字符，含工具输出），
     * 避免上下文断崖式丢失——保真度评估表明纯丢弃使 QA 保真率降为 0%。
     * 摘要消息位于 system 之后、保留消息之前，PTL 重试时会最先被丢弃（合理降级）。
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
        List<ChatMessage> dropped = nonSystemMessages.subList(0, startIdx);
        List<ChatMessage> recent = new ArrayList<>(nonSystemMessages.subList(startIdx, nonSystemMessages.size()));
        List<ChatMessage> result = new ArrayList<>(systemMessages.size() + recent.size() + 1);
        result.addAll(systemMessages);
        if (!dropped.isEmpty()) {
            result.add(buildDroppedDigest(dropped));
            log.info("[L5] 丢弃段摘要已生成: 覆盖 {} 条被丢弃消息", dropped.size());
        }
        result.addAll(recent);
        return result;
    }

    /**
     * 为被丢弃的消息段生成规则摘要：每条消息取首部片段（TEXT 与 TOOL 输出）。
     */
    private ChatMessage buildDroppedDigest(List<ChatMessage> dropped) {
        StringBuilder sb = new StringBuilder();
        sb.append("[紧急压缩·历史摘要] 以下为被压缩丢弃的 ").append(dropped.size()).append(" 条历史消息的片段:\n");
        for (ChatMessage msg : dropped) {
            String role = msg.getInfo() != null
                    && msg.getInfo().getType() == MessageInfo.MessageType.USER ? "用户" : "助手";
            if (msg.getParts() == null) continue;
            for (MessagePart part : msg.getParts()) {
                if (part.getType() == MsgPartType.TEXT && part.getText() != null && !part.getText().isBlank()) {
                    sb.append("- [").append(role).append("] ").append(headOf(part.getText())).append("\n");
                } else if (part.getType() == MsgPartType.TOOL && part.getState() != null
                        && part.getState().getOutput() != null && !part.getState().getOutput().isBlank()) {
                    sb.append("- [工具 ").append(part.getTool() != null ? part.getTool() : "unknown")
                            .append("] ").append(headOf(part.getState().getOutput())).append("\n");
                }
            }
        }

        String sessionId = dropped.get(0).getInfo() != null
                ? dropped.get(0).getInfo().getSessionId() : "unknown";
        Long createdAt = dropped.get(0).getInfo() != null
                && dropped.get(0).getInfo().getCreatedAt() != null
                ? dropped.get(0).getInfo().getCreatedAt() : System.currentTimeMillis();

        String msgId = "l5_digest_" + System.nanoTime();
        MessageInfo info = MessageInfo.infoBuilder()
                .type(MessageInfo.MessageType.ASSISTANT)
                .id(msgId).sessionId(sessionId)
                .createdAt(createdAt).updatedAt(createdAt).build();
        MessagePart part = MessagePart.builder()
                .type(MsgPartType.TEXT)
                .id("part_" + msgId).sessionID(sessionId).messageID(msgId)
                .text(sb.toString()).synthetic(true).build();
        return new ChatMessage(info, List.of(part));
    }

    private String headOf(String content) {
        String oneLine = content.replace("\n", " ").trim();
        return oneLine.length() <= DIGEST_CHARS_PER_MSG
                ? oneLine : oneLine.substring(0, DIGEST_CHARS_PER_MSG) + "…";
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