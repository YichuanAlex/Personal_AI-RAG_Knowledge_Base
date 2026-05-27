package com.winning.ihs.agentrt.base.service;

import com.winning.ihs.agentrt.base.mapper.MapperHolder;
import com.winning.ihs.agentrt.base.store.SessionRowMapper;
import com.winning.ihs.agentrt.core.project.Storage;
import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.utils.AgentRtTime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.*;

import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.base.model.MessagePart;

/**
 * 消息持久化 — standalone 文件 / cluster 库表 data JSON（对齐 TS PgSessionStore）。
 */
@Service
public class MessagePersistenceService {
    public static volatile MessagePersistenceService INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(MessagePersistenceService.class);
    private final MessageCacheManager cacheManager;
    private final MessagePartPersistence partPersistence;

    public MessagePersistenceService(MessageCacheManager cacheManager) {
        this.cacheManager = cacheManager;
        this.partPersistence = new MessagePartPersistence(cacheManager);
        INSTANCE = this;
    }

    public void addMessage(String sessionId, ChatMessage message) {
        if (Storage.isStandalone()) {
            Storage.write(new String[]{"message", sessionId, message.getInfo().getId()}, message.getInfo());
            for (MessagePart part : message.getParts()) {
                Storage.write(new String[]{"part", part.getMessageID(), part.getId()}, part);
            }
        } else {
            MapperHolder.INSTANCE.messageMapper.insertMessageRow(toMessageRow(message.getInfo(), true));
            touchSession(message.getInfo().getSessionId());
            for (MessagePart part : message.getParts()) {
                partPersistence.insertPartToDb(part);
            }
            if (Storage.shouldWriteSessionToDisk()) {
                Storage.write(new String[]{"message", sessionId, message.getInfo().getId()}, message.getInfo());
                for (MessagePart part : message.getParts()) {
                    Storage.write(new String[]{"part", part.getMessageID(), part.getId()}, part);
                }
            }
        }
        cacheManager.getCache().computeIfAbsent(sessionId, k -> new ArrayList<>()).add(message);
        log.debug("Added message {} to session {} ({} parts)", message.getInfo().getId(), sessionId, message.getParts().size());
    }

    public void updateMessage(MessageInfo info) {
        if (Storage.isStandalone()) {
            Storage.write(new String[]{"message", info.getSessionId(), info.getId()}, info);
        } else {
            MapperHolder.INSTANCE.messageMapper.updateMessageRow(toMessageRow(info, false));
            touchSession(info.getSessionId());
            if (Storage.shouldWriteSessionToDisk()) {
                Storage.write(new String[]{"message", info.getSessionId(), info.getId()}, info);
            }
        }
        List<ChatMessage> msgs = cacheManager.getCache().get(info.getSessionId());
        if (msgs != null) {
            for (ChatMessage msg : msgs) {
                if (msg.getInfo().getId().equals(info.getId())) {
                    msg.setInfo(info);
                    break;
                }
            }
        }
    }

    public void addPart(MessagePart part) {
        partPersistence.addPart(part);
    }

    public void updatePart(MessagePart part) {
        partPersistence.updatePart(part);
    }

    public void deletePart(String partId, String sessionId, String messageId) {
        partPersistence.deletePart(partId, sessionId, messageId);
    }

    public List<ChatMessage> getMessagesFromDb(String sessionId) {
        if (Storage.isStandalone()) {
            return loadStandaloneMessages(sessionId);
        }
        List<MessageInfo> rows = MapperHolder.INSTANCE.messageMapper.listMessageRows(sessionId);
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        List<MessagePart> partRows = MapperHolder.INSTANCE.messageMapper.listPartRowsBySession(sessionId);
        Map<String, List<MessagePart>> partsByMsg = new LinkedHashMap<>();
        for (MessagePart pr : partRows) {
            MessagePart part = SessionRowMapper.partRowToPart(
                    pr.getId(), pr.getMessageID(), pr.getSessionID(), pr.getData());
            partsByMsg.computeIfAbsent(pr.getMessageID(), k -> new ArrayList<>()).add(part);
        }
        List<ChatMessage> messages = new ArrayList<>();
        for (MessageInfo row : rows) {
            MessageInfo info = SessionRowMapper.messageRowToInfo(
                    row.getId(), row.getSessionId(), AgentRtTime.format(row.getCreatedAt()), row.getData());
            if (info.getUpdatedAt() == null) {
                info.setUpdatedAt(row.getUpdatedAt());
            }
            List<MessagePart> parts = partsByMsg.getOrDefault(info.getId(), List.of());
            messages.add(new ChatMessage(info, parts));
        }
        return messages;
    }

    public ChatMessage getMessageById(String sessionId, String messageId) {
        MessageInfo row = MapperHolder.INSTANCE.messageMapper.getMessageRow(messageId);
        if (row == null) {
            return null;
        }
        MessageInfo info = SessionRowMapper.messageRowToInfo(
                row.getId(), row.getSessionId(), AgentRtTime.format(row.getCreatedAt()), row.getData());
        List<MessagePart> parts = new ArrayList<>();
        for (MessagePart pr : MapperHolder.INSTANCE.messageMapper.listPartRowsByMessage(messageId)) {
            parts.add(SessionRowMapper.partRowToPart(
                    pr.getId(), pr.getMessageID(), pr.getSessionID(), pr.getData()));
        }
        return new ChatMessage(info, parts);
    }

    public void deleteMessagesBySession(String sessionId) {
        if (Storage.isStandalone()) {
            for (String[] msgKey : Storage.list(new String[]{"message", sessionId})) {
                String msgId = msgKey[msgKey.length - 1];
                for (String[] partKey : Storage.list(new String[]{"part", msgId})) {
                    Storage.remove(partKey);
                }
                Storage.remove(msgKey);
            }
        } else {
            List<MessageInfo> rows = MapperHolder.INSTANCE.messageMapper.listMessageRows(sessionId);
            if (rows != null) {
                for (MessageInfo row : rows) {
                    MapperHolder.INSTANCE.messageMapper.deletePartsByMessage(row.getId());
                }
            }
            MapperHolder.INSTANCE.messageMapper.deleteMessagesBySession(sessionId);
        }
        cacheManager.getCache().remove(sessionId);
    }

    /**
     * 全量替换会话消息 — 先删除旧记录，再逐条写入新记录。
     * 用于压缩管道替换消息列表后的 DB 同步。
     */
    public void replaceSessionMessages(String sessionId, List<ChatMessage> newMessages) {
        if (Storage.isStandalone()) {
            return; // standalone 模式无 DB
        }
        // 1. 仅从 DB 删除旧记录，不清除缓存（缓存已由 cacheManager.replaceMessages 写入新数据）
        List<MessageInfo> rows = MapperHolder.INSTANCE.messageMapper.listMessageRows(sessionId);
        if (rows != null) {
            for (MessageInfo row : rows) {
                MapperHolder.INSTANCE.messageMapper.deletePartsByMessage(row.getId());
            }
        }
        MapperHolder.INSTANCE.messageMapper.deleteMessagesBySession(sessionId);
        // 2. 逐条写入新记录到 DB
        for (ChatMessage msg : newMessages) {
            MapperHolder.INSTANCE.messageMapper.insertMessageRow(toMessageRow(msg.getInfo(), true));
            for (MessagePart part : msg.getParts()) {
                partPersistence.upsertPartToDb(part);
            }
        }
        touchSession(sessionId);
    }

    public void flushSessionToDb(String sessionId) {
        if (Storage.isStandalone()) {
            return;
        }
        List<ChatMessage> msgs = cacheManager.getCache().get(sessionId);
        if (msgs == null) {
            return;
        }
        for (ChatMessage msg : msgs) {
            MessageInfo existing = MapperHolder.INSTANCE.messageMapper.getMessageRow(msg.getInfo().getId());
            if (existing == null) {
                MapperHolder.INSTANCE.messageMapper.insertMessageRow(toMessageRow(msg.getInfo(), true));
                touchSession(sessionId);
            } else {
                MapperHolder.INSTANCE.messageMapper.updateMessageRow(toMessageRow(msg.getInfo(), false));
                touchSession(sessionId);
            }
            for (MessagePart part : msg.getParts()) {
                partPersistence.upsertPartToDb(part);
            }
        }
    }

    private List<ChatMessage> loadStandaloneMessages(String sessionId) {
        List<ChatMessage> messages = new ArrayList<>();
        List<String[]> msgKeys = Storage.list(new String[]{"message", sessionId});
        for (String[] msgKey : msgKeys) {
            try {
                MessageInfo info = Storage.read(msgKey, MessageInfo.class);
                List<MessagePart> parts = new ArrayList<>();
                for (String[] partKey : Storage.list(new String[]{"part", info.getId()})) {
                    try {
                        parts.add(Storage.read(partKey, MessagePart.class));
                    } catch (Storage.NotFoundError ignored) {
                    }
                }
                parts.sort(Comparator
                        .comparing((MessagePart p) -> {
                            if (p.getStartTime() != null) {
                                return p.getStartTime();
                            }
                            if (p.getState() != null && p.getState().getStartTime() != null) {
                                return p.getState().getStartTime();
                            }
                            return Long.MAX_VALUE;
                        })
                        .thenComparing(p -> p.getId() != null ? p.getId() : ""));
                messages.add(new ChatMessage(info, parts));
            } catch (Exception e) {
                log.error("getMessagesFromDb read error: {} for key={}", e.getMessage(), Arrays.toString(msgKey));
            }
        }
        return messages;
    }

    private static MessageInfo toMessageRow(MessageInfo info, boolean isInsert) {
        long now = System.currentTimeMillis();
        info.prepareForPersistence();
        if (isInsert) {
            if (info.getCreatedAt() == null) {
                info.setCreatedAt(now);
            }
        } else {
            MessageInfo existing = MapperHolder.INSTANCE.messageMapper.getMessageRow(info.getId());
            if (existing != null && existing.getCreatedAt() != null) {
                info.setCreatedAt(existing.getCreatedAt());
            } else if (info.getCreatedAt() == null) {
                info.setCreatedAt(now);
            }
        }
        if (info.getUpdatedAt() == null) {
            info.setUpdatedAt(now);
        }
        info.setData(SessionRowMapper.messageInfoToDataJson(info));
        return info;
    }

    private void touchSession(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        try {
            SessionService.INSTANCE.touchUpdatedAt(sessionId);
        } catch (Exception e) {
            log.warn("touch session failed: {}", e.getMessage());
        }
    }
}
