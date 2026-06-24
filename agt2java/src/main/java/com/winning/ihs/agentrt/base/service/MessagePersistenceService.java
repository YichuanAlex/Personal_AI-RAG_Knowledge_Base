package com.winning.ihs.agentrt.base.service;

import com.winning.ihs.agentrt.base.mapper.MapperHolder;
import com.winning.ihs.agentrt.base.store.SessionRowMapper;
import com.winning.ihs.agentrt.core.project.Storage;
import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.utils.AgentRtTime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
        if (Storage.isDisk()) {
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
        cacheManager.append(sessionId, message);
        log.debug("Added message {} to session {} ({} parts)", message.getInfo().getId(), sessionId, message.getParts().size());
    }

    public void updateMessage(MessageInfo info) {
        if (Storage.isDisk()) {
            Storage.write(new String[]{"message", info.getSessionId(), info.getId()}, info);
        } else {
            MapperHolder.INSTANCE.messageMapper.updateMessageRow(toMessageRow(info, false));
            touchSession(info.getSessionId());
            if (Storage.shouldWriteSessionToDisk()) {
                Storage.write(new String[]{"message", info.getSessionId(), info.getId()}, info);
            }
        }
        List<ChatMessage> msgs = cacheManager.peek(info.getSessionId());
        if (msgs == null) {
            return;
        }
        boolean synced = false;
        for (ChatMessage msg : msgs) {
            if (msg.getInfo().getId().equals(info.getId())) {
                msg.setInfo(info);
                synced = true;
                break;
            }
        }
        if (!synced) {
            cacheManager.invalidateIfLoaded(info.getSessionId());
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
        if (Storage.isDisk()) {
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
        if (Storage.isDisk()) {
            try {
                MessageInfo info = Storage.read(new String[]{"message", sessionId, messageId}, MessageInfo.class);
                List<MessagePart> parts = new ArrayList<>();
                for (String[] partKey : Storage.list(new String[]{"part", messageId})) {
                    try {
                        parts.add(Storage.read(partKey, MessagePart.class));
                    } catch (Storage.NotFoundError ignored) {
                    }
                }
                parts.sort(Comparator
                        .comparingLong((MessagePart p) -> {
                            if (p.getStartTime() != null) {
                                return p.getStartTime();
                            }
                            if (p.getState() != null && p.getState().getStartTime() != null) {
                                return p.getState().getStartTime();
                            }
                            return Long.MAX_VALUE;
                        })
                        .thenComparing(p -> p.getId() != null ? p.getId() : ""));
                return new ChatMessage(info, parts);
            } catch (Storage.NotFoundError e) {
                return null;
            }
        }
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
        if (Storage.isDisk()) {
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
        cacheManager.invalidate(sessionId);
    }

    /**
     * 全量替换会话消息 — 先删除旧记录，再逐条写入新记录（如 revert 回退）。
     *
     * <p>cluster：在单一事务内「删旧 + 写新」，避免中途失败留下半套数据；
     * standalone：删除旧 message/part 文件并写入新文件。
     */
    @Transactional
    public void replaceSessionMessages(String sessionId, List<ChatMessage> newMessages) {
        if (Storage.isDisk()) {
            // standalone：删旧文件 + 写新文件
            for (String[] msgKey : Storage.list(new String[]{"message", sessionId})) {
                String msgId = msgKey[msgKey.length - 1];
                for (String[] partKey : Storage.list(new String[]{"part", msgId})) {
                    Storage.remove(partKey);
                }
                Storage.remove(msgKey);
            }
            for (ChatMessage msg : newMessages) {
                Storage.write(new String[]{"message", sessionId, msg.getInfo().getId()}, msg.getInfo());
                for (MessagePart part : msg.getParts()) {
                    Storage.write(new String[]{"part", part.getMessageID(), part.getId()}, part);
                }
            }
            return;
        }
        // cluster：事务内删旧 + 逐条写新
        List<MessageInfo> rows = MapperHolder.INSTANCE.messageMapper.listMessageRows(sessionId);
        if (rows != null) {
            for (MessageInfo row : rows) {
                MapperHolder.INSTANCE.messageMapper.deletePartsByMessage(row.getId());
            }
        }
        MapperHolder.INSTANCE.messageMapper.deleteMessagesBySession(sessionId);
        for (ChatMessage msg : newMessages) {
            MapperHolder.INSTANCE.messageMapper.insertMessageRow(toMessageRow(msg.getInfo(), true));
            for (MessagePart part : msg.getParts()) {
                partPersistence.upsertPartToDb(part);
            }
        }
        touchSession(sessionId);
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
        sortMessagesChronologically(messages);
        return messages;
    }

    /** standalone 读盘：按 created_at、id 排序，对齐 cluster {@code ORDER BY created_at ASC, id ASC}。 */
    static void sortMessagesChronologically(List<ChatMessage> messages) {
        messages.sort(Comparator
                .comparingLong(MessagePersistenceService::messageCreatedAt)
                .thenComparing(m -> {
                    MessageInfo info = m.getInfo();
                    return info != null && info.getId() != null ? info.getId() : "";
                }));
    }

    static long messageCreatedAt(ChatMessage message) {
        if (message == null || message.getInfo() == null) {
            return Long.MAX_VALUE;
        }
        MessageInfo info = message.getInfo();
        Long created = info.getCreatedAt();
        if (created != null) {
            return created;
        }
        Map<String, Long> time = info.getTime();
        if (time != null && time.get("created") != null) {
            return time.get("created");
        }
        return Long.MAX_VALUE;
    }

    private static MessageInfo toMessageRow(MessageInfo info, boolean isInsert) {
        MessageInfo row = copyMessageInfo(info);
        long now = System.currentTimeMillis();
        row.prepareForPersistence();
        if (isInsert) {
            if (row.getCreatedAt() == null) {
                row.setCreatedAt(now);
            }
        } else {
            MessageInfo existing = MapperHolder.INSTANCE.messageMapper.getMessageRow(row.getId());
            if (existing != null && existing.getCreatedAt() != null) {
                row.setCreatedAt(existing.getCreatedAt());
            } else if (row.getCreatedAt() == null) {
                row.setCreatedAt(now);
            }
        }
        if (row.getUpdatedAt() == null) {
            row.setUpdatedAt(now);
        }
        row.setData(SessionRowMapper.messageInfoToDataJson(row));
        return row;
    }

    /** 落库行副本，避免 prepareForPersistence / setData 污染缓存中的活对象。 */
    private static MessageInfo copyMessageInfo(MessageInfo info) {
        try {
            return SessionRowMapper.mapper().convertValue(info, MessageInfo.class);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("copyMessageInfo failed id=" + info.getId(), e);
        }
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
