package com.winning.ihs.agentrt.chat.compact;

import com.winning.ihs.agentrt.msg.core.ChatMessage;

import java.util.List;

/**
    * L3 微压缩结果 — 包含压缩后的消息列表、节省的 token 数、折叠条数、是否需要继续到 L4
 */
public class L3MicroCompactResult {

    /** 压缩后的消息列表 */
    private final List<ChatMessage> messages;

    /** 节省的 token 数 */
    private final int tokensSaved;

    /** 折叠的工具结果条数 */
    private final int foldedCount;

    /** 是否需要继续到 L4（折叠后仍超限） */
    private final boolean shouldProceedToL4;

    /**
        * 构造微压缩结果
        * @param messages          压缩后的消息列表
        * @param tokensSaved       节省的 token 数
        * @param foldedCount       折叠的工具结果条数
        * @param shouldProceedToL4 是否需要继续到 L4
     */
    public L3MicroCompactResult(List<ChatMessage> messages, int tokensSaved,
                              int foldedCount, boolean shouldProceedToL4) {
        this.messages = messages;
        this.tokensSaved = tokensSaved;
        this.foldedCount = foldedCount;
        this.shouldProceedToL4 = shouldProceedToL4;
    }

    /** 获取压缩后的消息列表 */
    public List<ChatMessage> getMessages() { return messages; }

    /** 获取节省的 token 数 */
    public int getTokensSaved() { return tokensSaved; }

    /** 获取折叠的工具结果条数 */
    public int getFoldedCount() { return foldedCount; }

    /** 是否需要继续到 L4（折叠后仍超限） */
    public boolean shouldProceedToL4() { return shouldProceedToL4; }
}