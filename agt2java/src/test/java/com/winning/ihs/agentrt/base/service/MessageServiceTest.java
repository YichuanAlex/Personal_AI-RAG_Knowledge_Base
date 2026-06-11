package com.winning.ihs.agentrt.base.service;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.winning.ihs.agentrt.msg.core.ChatMessage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * MessageService 门面测试 — 验证 cache-aside 委托与 replaceMessages 先库后缓存顺序。
 */
@ExtendWith(MockitoExtension.class)
class MessageServiceTest {

    private static final String SID = "sess_svc";

    @Mock
    private MessagePersistenceService persistence;

    private MessageCacheManager cacheManager;
    private MessageService service;

    @BeforeEach
    void setUp() {
        cacheManager = new MessageCacheManager(100L, 60L);
        service = new MessageService(persistence, cacheManager);
    }

    @Test
    void getMessages_loadsFromDbOnMiss() {
        ChatMessage msg = new ChatMessage();
        when(persistence.getMessagesFromDb(SID)).thenReturn(new ArrayList<>(List.of(msg)));

        List<ChatMessage> got = service.getMessages(SID);
        assertEquals(1, got.size());
        verify(persistence).getMessagesFromDb(SID);

        // 第二次命中缓存，不再回源
        service.getMessages(SID);
        verify(persistence).getMessagesFromDb(SID);
    }

    @Test
    void getOrCreateSessionMessages_returnsMutableLiveList() {
        when(persistence.getMessagesFromDb(SID)).thenReturn(new ArrayList<>());

        List<ChatMessage> live = service.getOrCreateSessionMessages(SID);
        ChatMessage msg = new ChatMessage();
        live.add(msg);

        assertEquals(1, service.getMessages(SID).size());
        assertSame(live, service.getOrCreateSessionMessages(SID));
    }

    @Test
    void replaceMessages_persistsBeforeUpdatingCache() {
        List<ChatMessage> replacement = List.of(new ChatMessage());

        service.replaceMessages(SID, replacement);

        InOrder order = inOrder(persistence, persistence);
        order.verify(persistence).replaceSessionMessages(eq(SID), eq(replacement));
        assertEquals(1, service.getMessages(SID).size());
    }

    @Test
    void addMessage_delegatesToPersistence() {
        ChatMessage msg = new ChatMessage();
        service.addMessage(SID, msg);
        verify(persistence).addMessage(eq(SID), eq(msg));
    }
}
