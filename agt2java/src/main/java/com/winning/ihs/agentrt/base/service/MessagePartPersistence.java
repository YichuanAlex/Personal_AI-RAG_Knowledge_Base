package com.winning.ihs.agentrt.base.service;

import com.winning.ihs.agentrt.base.mapper.MapperHolder;
import com.winning.ihs.agentrt.base.store.SessionRowMapper;
import com.winning.ihs.agentrt.core.project.Storage;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.base.model.MessagePart;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * 消息 Part 持久化 — cluster 模式写入 agentrt_part.data（对齐 TS）。
 */
class MessagePartPersistence {

    private static final Logger log = LoggerFactory.getLogger(MessagePartPersistence.class);

    private final MessageCacheManager cacheManager;

    MessagePartPersistence(MessageCacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    void insertPartToDb(MessagePart part) {
        MapperHolder.INSTANCE.messageMapper.insertPartRow(preparePartRow(part, true));
    }

    void upsertPartToDb(MessagePart part) {
        MessagePart existing = MapperHolder.INSTANCE.messageMapper.getPartRow(part.getId());
        if (existing == null) {
            insertPartToDb(part);
        } else {
            MapperHolder.INSTANCE.messageMapper.updatePartRow(preparePartRow(part, false));
        }
    }

    void addPart(MessagePart part) {
        if (Storage.isStandalone()) {
            Storage.write(new String[]{"part", part.getMessageID(), part.getId()}, part);
        } else {
            insertPartToDb(part);
            if (Storage.shouldWriteSessionToDisk()) {
                Storage.write(new String[]{"part", part.getMessageID(), part.getId()}, part);
            }
        }
        syncCache(part);
    }

    void updatePart(MessagePart part) {
        if (Storage.isStandalone()) {
            Storage.write(new String[]{"part", part.getMessageID(), part.getId()}, part);
        } else {
            upsertPartToDb(part);
            if (Storage.shouldWriteSessionToDisk()) {
                Storage.write(new String[]{"part", part.getMessageID(), part.getId()}, part);
            }
        }
        syncCache(part);
    }

    void deletePart(String partId, String sessionId, String messageId) {
        if (Storage.isStandalone()) {
            Storage.remove(new String[]{"part", messageId, partId});
        } else {
            MapperHolder.INSTANCE.messageMapper.deletePart(partId);
        }
        if (cacheManager != null) {
            List<ChatMessage> msgs = cacheManager.peek(sessionId);
            if (msgs != null) {
                for (ChatMessage msg : msgs) {
                    if (msg.getInfo().getId().equals(messageId)) {
                        msg.getParts().removeIf(p -> p.getId().equals(partId));
                        break;
                    }
                }
            }
        }
    }

    private static MessagePart preparePartRow(MessagePart part, boolean isInsert) {
        MessagePart row = copyPart(part);
        long now = System.currentTimeMillis();
        Long createdAt = now;
        if (isInsert) {
            if (row.getState() != null && row.getState().getStartTime() != null) {
                createdAt = row.getState().getStartTime();
            }
        } else {
            MessagePart existing = MapperHolder.INSTANCE.messageMapper.getPartRow(row.getId());
            createdAt = existing != null && existing.getRowCreatedAt() != null
                    ? existing.getRowCreatedAt() : now;
        }
        row.setRowCreatedAt(createdAt);
        row.setRowUpdatedAt(now);
        row.setData(SessionRowMapper.partToDataJson(row));
        return row;
    }

    /** 落库行副本，避免 setData / row 元数据污染缓存中的活对象。 */
    private static MessagePart copyPart(MessagePart part) {
        try {
            return SessionRowMapper.mapper().convertValue(part, MessagePart.class);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("copyPart failed id=" + part.getId(), e);
        }
    }

    private void syncCache(MessagePart part) {
        if (cacheManager == null) {
            return;
        }
        String sessionId = part.getSessionID();
        String messageId = part.getMessageID();
        List<ChatMessage> msgs = cacheManager.peek(sessionId);
        if (msgs == null) {
            return;
        }
        boolean synced = false;
        for (ChatMessage msg : msgs) {
            if (msg.getInfo().getId().equals(messageId)) {
                boolean found = false;
                for (int i = 0; i < msg.getParts().size(); i++) {
                    if (msg.getParts().get(i).getId().equals(part.getId())) {
                        msg.getParts().set(i, part);
                        found = true;
                        break;
                    }
                }
                if (!found) {
                    msg.getParts().add(part);
                }
                synced = true;
                break;
            }
        }
        if (!synced) {
            log.debug("Part sync miss, invalidating session cache: session={}, message={}, part={}",
                    sessionId, messageId, part.getId());
            cacheManager.invalidateIfLoaded(sessionId);
        }
    }
}
