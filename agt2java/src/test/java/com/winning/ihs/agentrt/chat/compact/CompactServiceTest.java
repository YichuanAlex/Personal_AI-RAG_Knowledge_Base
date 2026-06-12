package com.winning.ihs.agentrt.chat.compact;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MsgPartType;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * CompactService 拼接路径测试 — 验证按消息序号而非字符串 ID 比较拼接新消息。
 */
class CompactServiceTest {

    private static final String SESSION = "sess_compact_splice";

    private MessageService originalMessageService;
    private CompactService service;

    @BeforeEach
    void setUp() {
        originalMessageService = MessageService.INSTANCE;
        service = new CompactService();
        CompactService.INSTANCE = service;
    }

    @AfterEach
    void tearDown() {
        service.clear(SESSION);
        MessageService.INSTANCE = originalMessageService;
    }

    private ChatMessage buildUserMessage(String id, String text) {
        MessageInfo info = MessageInfo.infoBuilder()
                .type(MessageInfo.MessageType.USER)
                .id(id).sessionId(SESSION)
                .createdAt(1000L).updatedAt(1000L).build();
        MessagePart part = MessagePart.builder()
                .type(MsgPartType.TEXT)
                .id("part-" + id).sessionID(SESSION)
                .messageID(id).text(text).build();
        return new ChatMessage(info, new ArrayList<>(List.of(part)));
    }

    @Test
    void getLLMMessages_splicesByListIndex_notStringCompare() {
        ChatMessage msgA = buildUserMessage("msg_a", "first");
        ChatMessage msgB = buildUserMessage("msg_z_last_compact", "compact tail");
        ChatMessage msgC = buildUserMessage("msg_b_newer", "after compact");

        List<ChatMessage> originals = List.of(msgA, msgB, msgC);
        MessageService messageService = mock(MessageService.class);
        MessageService.INSTANCE = messageService;
        when(messageService.getMessages(SESSION)).thenReturn(originals);

        List<ChatMessage> compactOnly = List.of(msgA, msgB);
        CompactContext ctx = new CompactContext(compactOnly, "msg_z_last_compact", 4, 100, System.currentTimeMillis());
        service.save(SESSION, ctx);

        List<ChatMessage> llmMsgs = service.getLLMMessages(SESSION);

        assertEquals(3, llmMsgs.size());
        assertEquals("msg_a", llmMsgs.get(0).getInfo().getId());
        assertEquals("msg_z_last_compact", llmMsgs.get(1).getInfo().getId());
        assertEquals("msg_b_newer", llmMsgs.get(2).getInfo().getId());
    }
}
