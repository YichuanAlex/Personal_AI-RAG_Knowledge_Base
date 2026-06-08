package com.winning.ihs.agentrt.base.service;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;;

import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.base.model.MessagePart;

/**
    * 消息服务门面 — 组合 MessagePersistenceService + MessageCacheManager，委托调用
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

    public void flushSessionToDb(String sessionId) {
        persistence.flushSessionToDb(sessionId);
    }

    // ===== 委托给 MessageCacheManager =====

    public List<ChatMessage> getMessages(String sessionId) {
        return cacheManager.getMessages(sessionId);
    }

    public List<ChatMessage> getOrCreateSessionMessages(String sessionId) {
        return cacheManager.getOrCreateSessionMessages(sessionId);
    }

    /**
        * 替换会话的全部消息列表 — 委托给 MessageCacheManager
        * 同时触发 DB 同步（调用 MessagePersistenceService.replaceSessionMessages）
     */
    public void replaceMessages(String sessionId, List<ChatMessage> newMessages) {
        cacheManager.replaceMessages(sessionId, newMessages);
        persistence.replaceSessionMessages(sessionId, newMessages);
    }

    public void loadSessionToCache(String sessionId) {
        cacheManager.loadSessionToCache(sessionId, persistence);
    }

    public Map<String, List<ChatMessage>> getMessageCache() {
        return cacheManager.getCache();
    }
}