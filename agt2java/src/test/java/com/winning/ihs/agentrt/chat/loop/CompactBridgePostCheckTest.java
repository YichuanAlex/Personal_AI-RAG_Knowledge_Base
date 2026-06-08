package com.winning.ihs.agentrt.chat.loop;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.chat.compact.CompactService;
import com.winning.ihs.agentrt.chat.compact.EntryPoint;
import com.winning.ihs.agentrt.chat.compact.PipelineResult;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.CompactionConfig;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import com.winning.ihs.agentrt.msg.part.ToolState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
    * CompactBridge POST_CHECK / StepFinish 集成测试
 */
class CompactBridgePostCheckTest {

    private static final String SESSION_ID = "sess_post_check";
    private static final String MODEL_ID = "glm-5.1";

    private MessageService originalMessageService;
    private CompactService originalCompactService;
    private CompactBridge originalCompactBridge;
    private GlobalBus originalGlobalBus;
    private CompactionConfig compactionConfig;
    private boolean originalUsePipeline;

    @BeforeEach
    void setUp() {
        originalMessageService = MessageService.INSTANCE;
        originalCompactService = CompactService.INSTANCE;
        originalCompactBridge = CompactBridge.INSTANCE;
        originalGlobalBus = GlobalBus.INSTANCE;

        compactionConfig = AgentRTProp.INSTANCE.getCompaction();
        originalUsePipeline = compactionConfig.isUsePipeline();

        MessageService messageService = mock(MessageService.class);
        MessageService.INSTANCE = messageService;
        CompactService compactService = new CompactService();
        CompactService.INSTANCE = compactService;
        CompactBridge.INSTANCE = new CompactBridge();
        GlobalBus.INSTANCE = mock(GlobalBus.class);
    }

    @AfterEach
    void tearDown() {
        compactionConfig.setUsePipeline(originalUsePipeline);
        CompactBridge.INSTANCE.removeSession(SESSION_ID);
        CompactService.INSTANCE.clear(SESSION_ID);

        MessageService.INSTANCE = originalMessageService;
        CompactService.INSTANCE = originalCompactService;
        CompactBridge.INSTANCE = originalCompactBridge;
        GlobalBus.INSTANCE = originalGlobalBus;
    }

    @Test
    void runPostCheckCompaction_returnsNullWhenUsePipelineDisabled() {
        compactionConfig.setUsePipeline(false);
        when(MessageService.INSTANCE.getMessages(SESSION_ID))
                .thenReturn(List.of(buildTextMessage("overflow candidate")));

        PipelineResult result = CompactBridge.INSTANCE.runPostCheckCompaction(SESSION_ID, MODEL_ID);

        assertNull(result);
    }

    @Test
    void runPostCheckCompaction_runsPipelineWhenUsePipelineEnabled() {
        compactionConfig.setUsePipeline(true);
        List<ChatMessage> overflowMessages = buildMessagesWithLargeToolResult();
        when(MessageService.INSTANCE.getMessages(SESSION_ID)).thenReturn(overflowMessages);

        PipelineResult result = CompactBridge.INSTANCE.runPostCheckCompaction(SESSION_ID, MODEL_ID);

        assertNotNull(result);
        assertEquals(EntryPoint.POST_CHECK, result.getEntryPoint());
        assertFalse(result.isFatal());
        assertNotNull(result.getResultMessages());
        assertNotNull(CompactService.INSTANCE.getLLMMessages(SESSION_ID));
    }

    @Test
    void runPostCheckIfNeeded_skipsWhenNotOverflow() {
        compactionConfig.setUsePipeline(true);
        compactionConfig.getOverflow().setPostCheckRatio(1.0);

        when(MessageService.INSTANCE.getMessages(SESSION_ID))
                .thenReturn(List.of(buildTextMessage("hello")));

        PipelineResult result = CompactBridge.INSTANCE.runPostCheckIfNeeded(SESSION_ID, MODEL_ID);

        assertNull(result);
    }

    private ChatMessage buildTextMessage(String text) {
        MessageInfo info = MessageInfo.infoBuilder()
                .type(MessageInfo.MessageType.USER)
                .id("msg_" + System.nanoTime())
                .sessionId(SESSION_ID)
                .createdAt(System.currentTimeMillis())
                .updatedAt(System.currentTimeMillis())
                .build();
        MessagePart part = MessagePart.builder()
                .type(MsgPartType.TEXT)
                .id("part_" + System.nanoTime())
                .sessionID(SESSION_ID)
                .messageID(info.getId())
                .text(text)
                .build();
        return new ChatMessage(info, new ArrayList<>(List.of(part)));
    }

    private List<ChatMessage> buildMessagesWithLargeToolResult() {
        List<ChatMessage> messages = new ArrayList<>();
        messages.add(buildTextMessage("用户查询"));
        messages.add(buildToolMessage("search", "X".repeat(500_000)));
        messages.add(buildTextMessage("助手回复"));
        return messages;
    }

    private ChatMessage buildToolMessage(String toolName, String output) {
        MessageInfo info = MessageInfo.infoBuilder()
                .type(MessageInfo.MessageType.ASSISTANT)
                .id("msg_tool_" + System.nanoTime())
                .sessionId(SESSION_ID)
                .createdAt(System.currentTimeMillis())
                .updatedAt(System.currentTimeMillis())
                .build();
        MessagePart toolPart = MessagePart.builder()
                .type(MsgPartType.TOOL)
                .id("part_tool_" + System.nanoTime())
                .sessionID(SESSION_ID)
                .messageID(info.getId())
                .tool(toolName)
                .callID("call_" + System.nanoTime())
                .build();
        ToolState state = ToolState.builder()
                .status(ToolState.ToolStatus.COMPLETED)
                .output(output)
                .build();
        toolPart.setState(state);
        return new ChatMessage(info, List.of(toolPart));
    }
}
