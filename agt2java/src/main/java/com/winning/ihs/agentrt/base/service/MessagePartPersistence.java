package com.winning.ihs.agentrt.base.service;

import com.winning.ihs.agentrt.base.mapper.MapperHolder;
import com.winning.ihs.agentrt.base.store.SessionRowMapper;
import com.winning.ihs.agentrt.core.project.Storage;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.base.model.MessagePart;

import java.util.List;

/**
 * 消息 Part 持久化 — cluster 模式写入 agentrt_part.data（对齐 TS）。
 */
class MessagePartPersistence {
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
            List<ChatMessage> msgs = cacheManager.getCache().get(sessionId);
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
        long now = System.currentTimeMillis();
        Long createdAt = now;
        if (isInsert) {
            if (part.getState() != null && part.getState().getStartTime() != null) {
                createdAt = part.getState().getStartTime();
            }
        } else {
            MessagePart existing = MapperHolder.INSTANCE.messageMapper.getPartRow(part.getId());
            createdAt = existing != null && existing.getRowCreatedAt() != null
                    ? existing.getRowCreatedAt() : now;
        }
        part.setRowCreatedAt(createdAt);
        part.setRowUpdatedAt(now);
        part.setData(SessionRowMapper.partToDataJson(part));
        return part;
    }

    private void syncCache(MessagePart part) {
        if (cacheManager == null) {
            return;
        }
        String sessionId = part.getSessionID();
        String messageId = part.getMessageID();
        List<ChatMessage> msgs = cacheManager.getCache().get(sessionId);
        if (msgs == null) {
            return;
        }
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
                break;
            }
        }
    }
}
