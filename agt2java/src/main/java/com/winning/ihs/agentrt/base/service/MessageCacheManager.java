package com.winning.ihs.agentrt.base.service;

import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;;
import com.winning.ihs.agentrt.msg.core.ChatMessage;

/**
    * 消息缓存管理器 — 为 prompt 处理期间提供快速流式读写访问
 */
@Service
public class MessageCacheManager {

    private final Map<String, List<ChatMessage>> messageCache = new ConcurrentHashMap<>();

    /** 供同包 MessagePersistenceService 访问缓存 */
    Map<String, List<ChatMessage>> getCache() {
        return messageCache;
    }

    /**
        * 获取 session 中全部消息（从缓存，用于 prompt 处理）
     */
    public List<ChatMessage> getMessages(String sessionId) {
        return messageCache.getOrDefault(sessionId, List.of());
    }

    /**
        * 获取或创建 session 的消息缓存列表
     */
    public List<ChatMessage> getOrCreateSessionMessages(String sessionId) {
        return messageCache.computeIfAbsent(sessionId, k -> new ArrayList<>());
    }

    /**
        * 替换会话的全部消息列表 — 用于压缩管道返回替换后的消息
        * 同步更新缓存并返回新列表的引用
     */
    public void replaceMessages(String sessionId, List<ChatMessage> newMessages) {
        messageCache.put(sessionId, new ArrayList<>(newMessages));
    }

    /**
        * 从 DB 加载 session 消息到缓存
     */
    public void loadSessionToCache(String sessionId, MessagePersistenceService persistence) {
        List<ChatMessage> msgs = persistence.getMessagesFromDb(sessionId);
        if (!msgs.isEmpty()) {
            messageCache.put(sessionId, new ArrayList<>(msgs));
        }
    }
}