package com.winning.ihs.agentrt.chat.loop;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.chat.compact.CompactContext;
import com.winning.ihs.agentrt.chat.compact.CompactService;
import com.winning.ihs.agentrt.chat.compact.EntryPoint;
import com.winning.ihs.agentrt.chat.compact.PipelineResult;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.CompactionConfig;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * R1：FATAL 结果不落库 + session.compact.fatal 事件。
 */
class CompactBridgeFatalTest {

    private static final String SESSION_ID = "sess_fatal_r1";
    private static final String MODEL_ID = "glm-5.1";

    private MessageService originalMessageService;
    private CompactService originalCompactService;
    private CompactBridge originalCompactBridge;
    private GlobalBus originalGlobalBus;
    private GlobalBus mockGlobalBus;
    private CompactionConfig compactionConfig;
    private double originalPostCheckRatio;
    private int originalKeepEmergency;
    private int originalFoldThreshold;
    private int originalPtlMaxRetries;

    @BeforeEach
    void setUp() {
        originalMessageService = MessageService.INSTANCE;
        originalCompactService = CompactService.INSTANCE;
        originalCompactBridge = CompactBridge.INSTANCE;
        originalGlobalBus = GlobalBus.INSTANCE;

        compactionConfig = AgentRTProp.INSTANCE.getCompaction();
        originalPostCheckRatio = compactionConfig.getOverflow().getPostCheckRatio();
        originalKeepEmergency = compactionConfig.getEmergency().getKeepEmergency();
        originalFoldThreshold = compactionConfig.getEmergency().getFoldThresholdChars();
        originalPtlMaxRetries = compactionConfig.getEmergency().getPtlMaxRetries();
        compactionConfig.getAutoCompact().setUseLlmSummary(false);

        MessageService messageService = mock(MessageService.class);
        MessageService.INSTANCE = messageService;
        CompactService compactService = new CompactService();
        CompactService.INSTANCE = compactService;
        CompactBridge.INSTANCE = new CompactBridge();
        mockGlobalBus = mock(GlobalBus.class);
        GlobalBus.INSTANCE = mockGlobalBus;
    }

    @AfterEach
    void tearDown() {
        compactionConfig.getOverflow().setPostCheckRatio(originalPostCheckRatio);
        compactionConfig.getEmergency().setKeepEmergency(originalKeepEmergency);
        compactionConfig.getEmergency().setFoldThresholdChars(originalFoldThreshold);
        compactionConfig.getEmergency().setPtlMaxRetries(originalPtlMaxRetries);
        CompactBridge.INSTANCE.removeSession(SESSION_ID);
        CompactService.INSTANCE.clear(SESSION_ID);
        MessageService.INSTANCE = originalMessageService;
        CompactService.INSTANCE = originalCompactService;
        CompactBridge.INSTANCE = originalCompactBridge;
        GlobalBus.INSTANCE = originalGlobalBus;
    }

    @Test
    void runPipeline_fatal_skipsSaveAndBroadcastsFatalEvent() throws Exception {
        compactionConfig.getOverflow().setPostCheckRatio(0.102);
        compactionConfig.getEmergency().setKeepEmergency(1);
        compactionConfig.getEmergency().setFoldThresholdChars(999_999);
        compactionConfig.getEmergency().setPtlMaxRetries(3);

        List<ChatMessage> originals = List.of(buildUserMessage("msg_prev", "有效快照"));
        when(MessageService.INSTANCE.getMessages(SESSION_ID)).thenReturn(originals);

        CompactContext previous = new CompactContext(
                new ArrayList<>(originals), "msg_prev", 4, 100, System.currentTimeMillis());
        CompactService.INSTANCE.save(SESSION_ID, previous);
        assertEquals(1, readGeneration(SESSION_ID));

        List<ChatMessage> fatalInput = buildFatalOverflowMessages();
        PipelineResult result = CompactBridge.INSTANCE.runPipeline(
                SESSION_ID, fatalInput, MODEL_ID, EntryPoint.PTL_ERROR);

        assertNotNull(result);
        assertTrue(result.isFatal());

        List<ChatMessage> llmAfter = CompactService.INSTANCE.getLLMMessages(SESSION_ID);
        assertEquals(1, llmAfter.size());
        assertEquals("msg_prev", llmAfter.get(0).getInfo().getId(), "FATAL 后应保留上次有效快照");
        assertEquals(1, readGeneration(SESSION_ID), "generation 不应因 FATAL 落库而递增");

        verify(mockGlobalBus, never()).broadcast(eq("session.compact.created"), anyMap());
        ArgumentCaptor<Map<String, Object>> eventCaptor = ArgumentCaptor.forClass(Map.class);
        verify(mockGlobalBus).broadcast(eq("session.compact.fatal"), eventCaptor.capture());
        Map<String, Object> event = eventCaptor.getValue();
        assertEquals("session.compact.fatal", event.get("type"));
        @SuppressWarnings("unchecked")
        Map<String, Object> props = (Map<String, Object>) event.get("properties");
        assertEquals(SESSION_ID, props.get("sessionID"));
        assertEquals(EntryPoint.PTL_ERROR.name(), props.get("entryPoint"));
        assertNotNull(props.get("hint"));
    }

    @Test
    void runPipeline_nonFatal_stillSavesAndBroadcastsCreated() {
        compactionConfig.getOverflow().setPreCheckRatio(0.001);
        List<ChatMessage> messages = List.of(buildUserMessage("msg_u1", "hello world"));
        when(MessageService.INSTANCE.getMessages(SESSION_ID)).thenReturn(messages);

        PipelineResult result = CompactBridge.INSTANCE.runPreCheckIfNeeded(SESSION_ID, MODEL_ID);

        assertNotNull(result);
        assertFalse(result.isFatal());
        assertTrue(CompactService.INSTANCE.hasCompact(SESSION_ID));
        verify(mockGlobalBus).broadcast(eq("session.compact.created"), anyMap());
        verify(mockGlobalBus, never()).broadcast(eq("session.compact.fatal"), anyMap());
    }

    private List<ChatMessage> buildFatalOverflowMessages() {
        List<ChatMessage> messages = new ArrayList<>();
        messages.add(buildUserMessage("msg_sys_like", "system hint"));
        for (int i = 0; i < 50; i++) {
            messages.add(buildUserMessage("msg_u" + i, "X".repeat(8000)));
        }
        return messages;
    }

    private ChatMessage buildUserMessage(String id, String text) {
        MessageInfo info = MessageInfo.infoBuilder()
                .type(MessageInfo.MessageType.USER)
                .id(id)
                .sessionId(SESSION_ID)
                .createdAt(System.currentTimeMillis())
                .updatedAt(System.currentTimeMillis())
                .build();
        MessagePart part = MessagePart.builder()
                .type(MsgPartType.TEXT)
                .id("part_" + id)
                .sessionID(SESSION_ID)
                .messageID(id)
                .text(text)
                .build();
        return new ChatMessage(info, List.of(part));
    }

    private int readGeneration(String sessionId) throws Exception {
        var field = CompactService.class.getDeclaredField("cache");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        var cache = (java.util.concurrent.ConcurrentHashMap<String, CompactContext>) field.get(CompactService.INSTANCE);
        CompactContext ctx = cache.get(sessionId);
        return ctx != null ? ctx.getGeneration() : 0;
    }
}
