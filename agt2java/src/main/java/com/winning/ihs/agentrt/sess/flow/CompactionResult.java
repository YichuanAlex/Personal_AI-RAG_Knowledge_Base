package com.winning.ihs.agentrt.sess.flow;

import java.util.List;;
import com.winning.ihs.agentrt.msg.core.ChatMessage;

/**
    * Result of a compaction operation
 */
// 压缩操作结果，包含压缩后的消息列表和是否实际执行了压缩的标记
public class CompactionResult {
    private List<ChatMessage> messages; // 压缩后的消息列表
    private boolean wasCompacted; // 是否实际执行了压缩操作

    public CompactionResult(List<ChatMessage> messages, boolean wasCompacted) {
        this.messages = messages;
        this.wasCompacted = wasCompacted;
    }

    public List<ChatMessage> getMessages() { return messages; }
    public void setMessages(List<ChatMessage> messages) { this.messages = messages; }
    public boolean isWasCompacted() { return wasCompacted; }
    public void setWasCompacted(boolean wasCompacted) { this.wasCompacted = wasCompacted; }
}