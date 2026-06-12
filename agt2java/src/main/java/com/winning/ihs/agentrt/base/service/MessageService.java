package com.winning.ihs.agentrt.base.service;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import org.springframework.stereotype.Service;

import java.util.List;

import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.base.model.MessagePart;


/**
 * 消息服务门面 — 组合 MessagePersistenceService + MessageCacheManager，委托调用。
 */
@Service
public class MessageService {

    /** 全局静态实例 */
    public static volatile MessageService INSTANCE;

    private final MessagePersistenceService persistence; // 消息持久化服务
    private final MessageCacheManager cacheManager; // 消息缓存管理器

    /** 构造方法：注入消息持久化服务和缓存管理器 */
    public MessageService(MessagePersistenceService persistence, MessageCacheManager cacheManager) {
        this.persistence = persistence;
        this.cacheManager = cacheManager;
        INSTANCE = this;
    }

    // ===== 委托给 MessagePersistenceService =====

    public void addMessage(String sessionId, ChatMessage message) {
        persistence.addMessage(sessionId, message);
    }

    public void updateMessage(MessageInfo info) {
        persistence.updateMessage(info);
    }

    public void addPart(MessagePart part) {
        persistence.addPart(part);
    }

    public void updatePart(MessagePart part) {
        persistence.updatePart(part);
    }

    public void deletePart(String partId, String sessionId, String messageId) {
        persistence.deletePart(partId, sessionId, messageId);
    }

    public List<ChatMessage> getMessagesFromDb(String sessionId) {
        return persistence.getMessagesFromDb(sessionId);
    }

    public ChatMessage getMessageById(String sessionId, String messageId) {
        return persistence.getMessageById(sessionId, messageId);
    }

    public void deleteMessagesBySession(String sessionId) {
        persistence.deleteMessagesBySession(sessionId);
    }

    // ===== 委托给 MessageCacheManager（cache-aside，回源 loader 注入持久化层） =====

    /** 读取会话消息（cache-aside，miss 回源 DB）；返回只读视图。 */
    public List<ChatMessage> getMessages(String sessionId) {
        return cacheManager.getMessages(sessionId, persistence::getMessagesFromDb);
    }

    /** 获取会话的可变内部列表（cache-aside 回源）；供内部写穿透场景使用。 */
    public List<ChatMessage> getOrCreateSessionMessages(String sessionId) {
        return cacheManager.loadOrCreate(sessionId, persistence::getMessagesFromDb);
    }

    /**
     * 全量替换会话消息（如 revert 回退）— 先持久化（事务内删旧+写新），成功后再更新缓存。
     * 压缩管道不再调用此方法；压缩结果写入 {@code CompactService}，原始消息保持完整。
     */
    public void replaceMessages(String sessionId, List<ChatMessage> newMessages) {
        persistence.replaceSessionMessages(sessionId, newMessages);
        cacheManager.replaceMessages(sessionId, newMessages);
    }

    /** 缓存运行统计（命中率/淘汰数等），用于可观测性。 */
    public com.github.benmanes.caffeine.cache.stats.CacheStats getCacheStats() {
        return cacheManager.stats();
    }

    /** 当前缓存的会话数。 */
    public long getCachedSessionCount() {
        return cacheManager.size();
    }
}