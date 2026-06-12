package com.winning.ihs.agentrt.chat.compact;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MsgPartType;

import java.util.ArrayList;
import java.util.List;

/**
 * 压缩上下文 — 内存中的压缩结果数据结构。
 * 存储：管道输出的压缩消息列表 + 元数据。
 * 用途：CompactService 内部缓存，LLM 拼接路径。
 */
public class CompactContext {

    /** 管道输出的压缩消息列表（摘要 + 尾部保护消息） */
    private List<ChatMessage> compactMessages;

    /** 管道输出中最后一条原始消息的 ID（LLM 拼接起点） */
    private String lastOriginalMsgId;

    /** 达到的压缩层数（1~5） */
    private int layer;

    /** 压缩后估算 token 数 */
    private int tokenCount;

    /** 压缩时间戳（毫秒） */
    private long compactAt;

    /** 链式压缩代数（同会话第 N 次落库） */
    private int generation;

    public CompactContext() {}

    public CompactContext(List<ChatMessage> compactMessages, String lastOriginalMsgId,
                         int layer, int tokenCount, long compactAt) {
        this.compactMessages = compactMessages;
        this.lastOriginalMsgId = lastOriginalMsgId;
        this.layer = layer;
        this.tokenCount = tokenCount;
        this.compactAt = compactAt;
    }

    /**
     * 从 PipelineResult 构造 CompactContext。
     * lastOriginalMsgId 取 resultMessages 中最后一个非压缩摘要消息的 ID。
     * 压缩摘要消息特征：SYSTEM 类型 + 包含 COMPACT part。
     */
    public static CompactContext fromPipelineResult(PipelineResult result) {
        List<ChatMessage> msgs = result.getResultMessages();
        String lastOriginalId = findLastOriginalMsgId(msgs);

        return new CompactContext(
                msgs,
                lastOriginalId,
                result.getLayerReached(),
                result.getTotalTokensSaved() > 0 ? estimateTokenCount(msgs) : 0,
                System.currentTimeMillis()
        );
    }

    /**
     * 从 PipelineResult 构造，使用自定义消息列表（ensureUserMessagePreserved 修正后）。
     */
    public static CompactContext fromPipelineResult(PipelineResult result, List<ChatMessage> overrideMessages) {
        String lastOriginalId = findLastOriginalMsgId(overrideMessages);

        return new CompactContext(
                overrideMessages,
                lastOriginalId,
                result.getLayerReached(),
                estimateTokenCount(overrideMessages),
                System.currentTimeMillis()
        );
    }

    /**
     * 在管道输出消息列表中，找最后一个非压缩摘要消息的 ID。
     * 压缩摘要消息 = SYSTEM 类型 + 包含 MsgPartType.COMPACT part。
     * 原始消息 = USER/ASSISTANT 类型 或 SYSTEM 类型但不含 COMPACT part。
     * 从尾部往前找，优先找 USER/ASSISTANT 类型。
     */
    private static String findLastOriginalMsgId(List<ChatMessage> msgs) {
        if (msgs == null || msgs.isEmpty()) return null;

        for (int i = msgs.size() - 1; i >= 0; i--) {
            ChatMessage msg = msgs.get(i);
            if (msg.getInfo() == null) continue;
            MessageInfo.MessageType type = msg.getInfo().getType();
            // USER 或 ASSISTANT 类型一定是原始消息
            if (type == MessageInfo.MessageType.USER || type == MessageInfo.MessageType.ASSISTANT) {
                return msg.getInfo().getId();
            }
            // SYSTEM 类型但不含 COMPACT part，也是原始消息（如系统提示）
            if (type == MessageInfo.MessageType.SYSTEM && !hasCompactPart(msg)) {
                return msg.getInfo().getId();
            }
        }
        // 兜底：取最后一条消息的 ID
        ChatMessage last = msgs.get(msgs.size() - 1);
        return last.getInfo() != null ? last.getInfo().getId() : null;
    }

    /** 判断消息是否包含 COMPACT 类型的 part */
    private static boolean hasCompactPart(ChatMessage msg) {
        if (msg.getParts() == null) return false;
        for (var part : msg.getParts()) {
            if (part.getType() == MsgPartType.COMPACT) return true;
        }
        return false;
    }

    /** 粗略估算消息列表 token 数 */
    private static int estimateTokenCount(List<ChatMessage> msgs) {
        return L0TokenEstimatorV2.estimateTokens(msgs);
    }

    // ===== getters / setters =====

    public List<ChatMessage> getCompactMessages() { return compactMessages; }
    public void setCompactMessages(List<ChatMessage> compactMessages) { this.compactMessages = compactMessages; }
    public String getLastOriginalMsgId() { return lastOriginalMsgId; }
    public void setLastOriginalMsgId(String lastOriginalMsgId) { this.lastOriginalMsgId = lastOriginalMsgId; }
    public int getLayer() { return layer; }
    public void setLayer(int layer) { this.layer = layer; }
    public int getTokenCount() { return tokenCount; }
    public void setTokenCount(int tokenCount) { this.tokenCount = tokenCount; }
    public long getCompactAt() { return compactAt; }
    public void setCompactAt(long compactAt) { this.compactAt = compactAt; }
    public int getGeneration() { return generation; }
    public void setGeneration(int generation) { this.generation = generation; }
}