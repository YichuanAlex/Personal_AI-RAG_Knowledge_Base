package com.winning.ihs.agentrt.chat.compact;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.core.config.CompactionConfig;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import com.winning.ihs.agentrt.sess.flow.SummaryGenerator;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * L4 自动摘要处理器 — 优先调用 CompactionAgent LLM 摘要，失败时降级为规则摘要。
 * <p>
 * 流程：
 * 1. 取前 summaryRatio 的消息
 * 2. 调用 CompactionAgent LLM 生成摘要（可配置关闭）
 * 3. LLM 失败时降级为规则拼接 / SummaryGenerator
 * 4. 保留最后 tailProtection 条原始消息
 * 5. 合并为 [摘要消息] + [尾部保护消息] 的列表
 */
public class L4AutoCompactHandler {

    private static final Logger log = LoggerFactory.getLogger(L4AutoCompactHandler.class);

    private final L4CompactionCircuitBreaker circuitBreaker;
    private final L4LlmSummarizer llmSummarizer;

    public L4AutoCompactHandler() {
        this(null, L4LlmSummarizer.DEFAULT);
    }

    public L4AutoCompactHandler(L4CompactionCircuitBreaker circuitBreaker) {
        this(circuitBreaker, L4LlmSummarizer.DEFAULT);
    }

    L4AutoCompactHandler(L4CompactionCircuitBreaker circuitBreaker, L4LlmSummarizer llmSummarizer) {
        this.circuitBreaker = circuitBreaker;
        this.llmSummarizer = llmSummarizer != null ? llmSummarizer : L4LlmSummarizer.DEFAULT;
    }

    /**
     * 执行 L4 自动摘要压缩。
     *
     * @param messages 原始消息列表
     * @param config   压缩配置
     * @return 压缩后的消息列表
     */
    public List<ChatMessage> execute(List<ChatMessage> messages, CompactionConfig config, String sessionId) {
        if (messages == null || messages.isEmpty()) {
            return new ArrayList<>(messages != null ? messages : List.of());
        }

        CompactionConfig.AutoCompactConfig autoConfig = config.getAutoCompact();
        double summaryRatio = autoConfig.getSummaryRatio();
        int tailProtection = autoConfig.getTailProtection();

        // 消息数少于尾保时不再原样返回：走到 L4 必已超限（少消息大 payload 场景），
        // 原样返回会击穿到 L5 紧急降级（评估 F1）。改为缩小尾保继续摘要。
        if (messages.size() <= tailProtection) {
            tailProtection = Math.max(1, messages.size() / 2);
            log.info("[L4] 消息数 {} ≤ 尾保 {}，缩小尾保至 {} 继续摘要",
                    messages.size(), autoConfig.getTailProtection(), tailProtection);
        }

        int summaryEndIndex = (int) Math.ceil(messages.size() * summaryRatio);
        int tailStartIndex = Math.max(0, messages.size() - tailProtection);

        if (summaryEndIndex > tailStartIndex) {
            summaryEndIndex = tailStartIndex;
        }

        if (summaryEndIndex <= 0) {
            return new ArrayList<>(messages);
        }

        List<ChatMessage> toSummarize = new ArrayList<>(messages.subList(0, summaryEndIndex));
        List<String> carriedFacts = new ArrayList<>();
        List<ChatMessage> freshToSummarize = new ArrayList<>();
        for (ChatMessage msg : toSummarize) {
            if (CompactFactExtractor.hasCompactPart(msg)) {
                String factText = CompactFactExtractor.extractCompactText(msg);
                if (!factText.isBlank()) {
                    carriedFacts.add(factText);
                }
            } else {
                freshToSummarize.add(msg);
            }
        }

        String newSummary = generateSummaryText(freshToSummarize, config);
        String summaryText = CompactFactExtractor.mergeWithCarriedFacts(
                carriedFacts, newSummary, autoConfig.getFactCarryMaxChars());

        String compactMsgId = "compact_" + UUID.randomUUID().toString().substring(0, 12);
        String compactPartId = "compact_part_" + UUID.randomUUID().toString().substring(0, 12);
        String effectiveSessionId = sessionId != null ? sessionId : "compact_session";

        MessageInfo summaryInfo = MessageInfo.infoBuilder()
                .type(MessageInfo.MessageType.SYSTEM)
                .id(compactMsgId)
                .sessionId(effectiveSessionId)
                .createdAt(System.currentTimeMillis())
                .updatedAt(System.currentTimeMillis())
                .build();

        MessagePart summaryPart = MessagePart.builder()
                .type(MsgPartType.COMPACT)
                .id(compactPartId)
                .sessionID(effectiveSessionId)
                .messageID(compactMsgId)
                .text(summaryText)
                .synthetic(true)
                .build();

        ChatMessage summaryMsg = new ChatMessage(summaryInfo, List.of(summaryPart));

        List<ChatMessage> result = new ArrayList<>();
        result.add(summaryMsg);

        for (int i = tailStartIndex; i < messages.size(); i++) {
            result.add(messages.get(i));
        }

        log.debug("[L4] 自动摘要完成, 原始={}条, 摘要={}, 结果={}条",
                messages.size(), summaryEndIndex, result.size());
        return result;
    }

    /**
     * 生成摘要文本：优先 LLM（带业务超时），失败/超时降级规则摘要。
     * <p>
     * L4 在 PRE_CHECK 路径同步阻塞 turn 启动，HTTP 层超时（fetchTimeout 300s）过长，
     * 故加业务级超时（llmTimeoutMs，默认 30s），超时即降级规则摘要，后台调用结果丢弃。
     */
    private String generateSummaryText(List<ChatMessage> toSummarize, CompactionConfig config) {
        CompactionConfig.AutoCompactConfig autoConfig = config.getAutoCompact();
        if (autoConfig.isUseLlmSummary()) {
            try {
                java.util.concurrent.CompletableFuture<String> future =
                        java.util.concurrent.CompletableFuture.supplyAsync(
                                () -> llmSummarizer.summarize(toSummarize));
                String llmSummary = future.get(
                        autoConfig.getLlmTimeoutMs(), java.util.concurrent.TimeUnit.MILLISECONDS);
                log.info("[L4] CompactionAgent LLM 摘要成功, 消息数={}", toSummarize.size());
                if (circuitBreaker != null) {
                    circuitBreaker.recordSuccess();
                }
                return llmSummary;
            } catch (java.util.concurrent.TimeoutException e) {
                log.warn("[L4] LLM 摘要超时（>{}ms），降级规则摘要", autoConfig.getLlmTimeoutMs());
                if (circuitBreaker != null) {
                    circuitBreaker.recordFailure();
                }
            } catch (Exception e) {
                log.warn("[L4] LLM 摘要失败，降级规则摘要: {}", e.getMessage());
                if (circuitBreaker != null) {
                    circuitBreaker.recordFailure();
                }
            }
        }
        return buildRuleBasedSummary(toSummarize, config);
    }

    /**
     * 规则摘要 — LLM 不可用时的 fallback。
     */
    private String buildRuleBasedSummary(List<ChatMessage> toSummarize, CompactionConfig config) {
        if (config.getAutoCompact().isUseStructuralFallback()) {
            return SummaryGenerator.generateStructuralSummary(toSummarize);
        }

        StringBuilder summaryBuilder = new StringBuilder();
        summaryBuilder.append("[compact summary]\n");
        summaryBuilder.append("以下是对话历史的摘要，保留了关键信息:\n\n");

        int maxCharsPerMsg = config.getAutoCompact().getMaxCharsPerSummaryMsg();
        for (ChatMessage msg : toSummarize) {
            String text = extractPureText(msg);
            if (!text.isEmpty()) {
                String typeLabel = getMessageTypeLabel(msg);
                if (text.length() > maxCharsPerMsg) {
                    text = text.substring(0, maxCharsPerMsg) + "...[truncated]";
                }
                summaryBuilder.append(typeLabel).append(": ").append(text).append("\n");
            }
        }

        summaryBuilder.append("\n[以上为摘要部分，以下是最近对话的完整内容]");
        return summaryBuilder.toString();
    }

    /**
     * 从单条消息中提取纯文本（用于摘要拼接）。
     */
    private String extractPureText(ChatMessage msg) {
        if (msg == null || msg.getParts() == null) {
            return "";
        }

        StringBuilder sb = new StringBuilder();
        for (MessagePart part : msg.getParts()) {
            if (part.getText() != null && !part.getText().isEmpty()) {
                sb.append(part.getText());
            }
            if (part.getType() == MsgPartType.TOOL && part.getState() != null
                    && part.getState().getOutput() != null) {
                String output = part.getState().getOutput();
                if (output.length() > 200) {
                    sb.append(output.substring(0, 200) + "...[truncated]");
                } else {
                    sb.append(output);
                }
            }
        }
        return sb.toString();
    }

    /**
     * 获取消息类型标签（用于摘要中标注消息类型）。
     */
    private String getMessageTypeLabel(ChatMessage msg) {
        if (msg.getInfo() == null) {
            return "[未知]";
        }
        switch (msg.getInfo().getType()) {
            case USER:
                return "[用户]";
            case ASSISTANT:
                return "[助手]";
            case SYSTEM:
                return "[系统]";
            default:
                return "[未知]";
        }
    }
}
