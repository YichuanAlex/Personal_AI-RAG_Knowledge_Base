package com.winning.ihs.agentrt.chat.loop;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.sess.flow.SessionCompaction;


/**
 * 会话消息存储 — 管理每个会话的消息缓存。
 *
 * 从 MainLoop.java 提取：messageStore 字段、getOrCreateSessionMessages()、getMessages()、getMessageStore()。
 */
public class SessionMsgStore {

    /** 每个会话的消息存储 — 与 PromptService 和 SessionCompaction 共享 */
    private final Map<String, List<ChatMessage>> messageStore =
            new java.util.concurrent.ConcurrentHashMap<>(); // 会话消息存储 — 与 PromptService 和 SessionCompaction 共享

    /**
     * 获取或创建会话的消息列表。
     * 对应 TS MessageV2.stream(sessionID)。
     */
    public List<ChatMessage> getOrCreateSessionMessages(String sessionId) {
        List<ChatMessage> msgs = messageStore.computeIfAbsent(sessionId, k -> new ArrayList<>());
        SessionCompaction.INSTANCE.getMessageStore().putIfAbsent(sessionId, msgs);
        return msgs;
    }

    /**
     * 获取会话消息（只读快照）。
     */
    public List<ChatMessage> getMessages(String sessionId) {
        return messageStore.getOrDefault(sessionId, List.of());
    }

    /**
     * 获取原始消息存储 map。
     */
    public Map<String, List<ChatMessage>> getMessageStore() {
        return messageStore;
    }
}