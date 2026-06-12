package com.winning.ihs.agentrt.base.service;

import org.junit.jupiter.api.Test;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.store.SessionRowMapper;
import com.winning.ihs.agentrt.msg.core.MsgPartType;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 验证落库前 Jackson 深拷贝策略：副本上的 row 字段写入不污染缓存活对象。
 */
class MessagePersistenceCopyTest {

    @Test
    void copyPart_rowFieldsDoNotMutateLiveObject() {
        MessagePart live = MessagePart.builder()
                .type(MsgPartType.TEXT)
                .id("part_1")
                .sessionID("sess_1")
                .messageID("msg_1")
                .text("hello")
                .build();

        MessagePart row = SessionRowMapper.mapper().convertValue(live, MessagePart.class);
        row.setRowCreatedAt(1000L);
        row.setRowUpdatedAt(2000L);
        row.setData("{\"text\":\"hello\"}");

        assertNull(live.getRowCreatedAt());
        assertNull(live.getRowUpdatedAt());
        assertNull(live.getData());
        assertEquals("hello", live.getText());
    }

    @Test
    void copyMessageInfo_rowFieldsDoNotMutateLiveObject() {
        MessageInfo live = MessageInfo.infoBuilder()
                .id("msg_1")
                .sessionId("sess_1")
                .modelID("glm-5.1")
                .build();

        MessageInfo row = SessionRowMapper.mapper().convertValue(live, MessageInfo.class);
        row.prepareForPersistence();
        row.setData("{\"modelID\":\"glm-5.1\"}");

        assertNull(live.getData());
        assertEquals("glm-5.1", live.getModelID());
    }
}
