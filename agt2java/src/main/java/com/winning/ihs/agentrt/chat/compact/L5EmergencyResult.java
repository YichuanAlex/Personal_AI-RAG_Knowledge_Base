package com.winning.ihs.agentrt.chat.compact;

import com.winning.ihs.agentrt.msg.core.ChatMessage;

import java.util.List;

/**
    * 紧急降级结果 — L5 处理后的输出封装
    * <p>
    * 包含降级后的消息列表、是否需要终止/reset（FATAL）、
    * PTL 重试次数以及到达的层数标识
 */
public class L5EmergencyResult {

    /** 降级后的消息列表 */
    private final List<ChatMessage> messages;

    /** 是否需要终止/reset（3次PTL重试后仍超限时为 true） */
    private final boolean isFatal;

    /** PTL 重试次数 */
    private final int retryCount;

    /** 到达的层数（L5 对应 5） */
    private final int layerReached;

    /**
        * 构造紧急降级结果
        * @param messages    降级后的消息列表
        * @param isFatal     是否需要终止/reset
        * @param retryCount  PTL 重试次数
        * @param layerReached 到达的层数
     */
    public L5EmergencyResult(List<ChatMessage> messages, boolean isFatal, int retryCount, int layerReached) {
        this.messages = messages;
        this.isFatal = isFatal;
        this.retryCount = retryCount;
        this.layerReached = layerReached;
    }

    /** 创建非 FATAL 的正常结果 */
    public static L5EmergencyResult ok(List<ChatMessage> messages, int retryCount) {
        return new L5EmergencyResult(messages, false, retryCount, 5);
    }

    /** 创建 FATAL 结果（3次重试后仍超限） */
    public static L5EmergencyResult fatal(List<ChatMessage> messages, int retryCount) {
        return new L5EmergencyResult(messages, true, retryCount, 5);
    }

    public List<ChatMessage> getMessages() {
        return messages;
    }

    public boolean isFatal() {
        return isFatal;
    }

    public int getRetryCount() {
        return retryCount;
    }

    public int getLayerReached() {
        return layerReached;
    }
}