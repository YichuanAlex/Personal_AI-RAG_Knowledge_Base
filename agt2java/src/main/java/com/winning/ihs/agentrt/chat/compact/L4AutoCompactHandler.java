package com.winning.ihs.agentrt.chat.compact;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.core.config.CompactionConfig;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MsgPartType;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * L4 自动摘要处理器 — 将前 70% 消息拼接为摘要，保留尾部保护消息。
 * <p>
 * 当前阶段为简化实现（不调用 LLM），等引擎接入后替换为真正的 LLM 摘要调用。
 * <p>
 * 简化实现流程：
 * 1. 取前 summaryRatio(70%) 的消息
 * 2. 从这些消息中提取纯文本
 * 3. 拼接为一条摘要消息（COMPACT 类型）
 * 4. 保留最后 tailProtection 条原始消息
 * 5. 合并为 [摘要消息] + [尾部保护消息] 的列表
 */
public class L4AutoCompactHandler {

    private static final Logger log = LoggerFactory.getLogger(L4AutoCompactHandler.class);

    private final L4CompactionCircuitBreaker circuitBreaker;

    public L4AutoCompactHandler() {
        this(null);
    }

    public L4AutoCompactHandler(L4CompactionCircuitBreaker circuitBreaker) {
        this.circuitBreaker = circuitBreaker;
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

        if (messages.size() <= tailProtection) {
            return new ArrayList<>(messages);
        }

        int summaryEndIndex = (int) Math.ceil(messages.size() * summaryRatio);
        int tailStartIndex = Math.max(0, messages.size() - tailProtection);

        if (summaryEndIndex > tailStartIndex) {
            summaryEndIndex = tailStartIndex;
        }

        if (summaryEndIndex <= 0) {
            return new ArrayList<>(messages);
        }

        StringBuilder summaryBuilder = new StringBuilder();
        summaryBuilder.append("[compact summary]\n");
        summaryBuilder.append("以下是对话历史的摘要，保留了关键信息:\n\n");

        int maxCharsPerMsg = config.getAutoCompact().getMaxCharsPerSummaryMsg();
        for (int i = 0; i < summaryEndIndex; i++) {
            ChatMessage msg = messages.get(i);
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
                .text(summaryBuilder.toString())
                .synthetic(true)
                .build();

        ChatMessage summaryMsg = new ChatMessage(summaryInfo, List.of(summaryPart));

        List<ChatMessage> result = new ArrayList<>();
        result.add(summaryMsg);

        for (int i = tailStartIndex; i < messages.size(); i++) {
            result.add(messages.get(i));
        }

        if (circuitBreaker != null) {
            circuitBreaker.recordSuccess();
        }

        log.debug("[L4] 自动摘要完成, 原始={}条, 摘要={}, 结果={}条",
                messages.size(), summaryEndIndex, result.size());
        return result;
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