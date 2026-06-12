package com.winning.ihs.agentrt.chat.loop;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.chat.compact.CompactService;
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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * CompactBridge 预防性修剪集成测试 — postLoopPrune 写 CompactService、不改原始消息。
 */
class CompactBridgePreventivePruneTest {

    private static final String SESSION_ID = "sess_preventive_prune";

    private MessageService originalMessageService;
    private CompactService originalCompactService;
    private CompactBridge originalCompactBridge;
    private GlobalBus originalGlobalBus;
    private CompactionConfig compactionConfig;
    private boolean originalPrune;

    @BeforeEach
    void setUp() {
        originalMessageService = MessageService.INSTANCE;
        originalCompactService = CompactService.INSTANCE;
        originalCompactBridge = CompactBridge.INSTANCE;
        originalGlobalBus = GlobalBus.INSTANCE;

        compactionConfig = AgentRTProp.INSTANCE.getCompaction();
        originalPrune = compactionConfig.isPrune();

        MessageService.INSTANCE = mock(MessageService.class);
        CompactService.INSTANCE = new CompactService();
        CompactBridge.INSTANCE = new CompactBridge();
        GlobalBus.INSTANCE = mock(GlobalBus.class);
        compactionConfig.setPrune(true);
    }

    @AfterEach
    void tearDown() {
        compactionConfig.setPrune(originalPrune);
        CompactService.INSTANCE.clear(SESSION_ID);
        MessageService.INSTANCE = originalMessageService;
        CompactService.INSTANCE = originalCompactService;
        CompactBridge.INSTANCE = originalCompactBridge;
        GlobalBus.INSTANCE = originalGlobalBus;
    }

    @Test
    void postLoopPrune_writesCompactService_withoutMutatingOriginalMessages() {
        List<ChatMessage> originals = buildConversationWithOldToolOutputs(15);
        when(MessageService.INSTANCE.getMessages(SESSION_ID)).thenReturn(originals);

        // 记录原始消息第 0 条工具输出（应位于「保留最近 10 条」之外）
        String originalToolOutput = originals.get(0).getParts().get(0).getState().getOutput();
        assertTrue(originalToolOutput.length() > 100);

        CompactBridge.INSTANCE.postLoopPrune(SESSION_ID, originals);

        // 原始 MessageService 视图不变
        assertEquals(originalToolOutput,
                originals.get(0).getParts().get(0).getState().getOutput());
        assertEquals(MsgPartType.TOOL, originals.get(0).getParts().get(0).getType());

        // LLM 可见路径已修剪
        List<ChatMessage> llmMsgs = CompactService.INSTANCE.getLLMMessages(SESSION_ID);
        assertEquals(15, llmMsgs.size());
        String llmFirstPartText = llmMsgs.get(0).getParts().get(0).getText();
        assertTrue(llmFirstPartText.contains("tool result pruned"),
                "旧消息工具结果应被占位文本替换");
        assertFalse(llmFirstPartText.contains(originalToolOutput.substring(0, 50)),
                "LLM 路径不应保留完整旧工具输出");

        // 最近 10 条消息的工具结果保持完整
        String recentToolOutput = llmMsgs.get(14).getParts().get(0).getState().getOutput();
        assertEquals("RECENT_TOOL_OUTPUT", recentToolOutput);
    }

    private List<ChatMessage> buildConversationWithOldToolOutputs(int count) {
        List<ChatMessage> messages = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            boolean isRecent = i >= count - 10;
            String toolOutput = isRecent ? "RECENT_TOOL_OUTPUT" : "OLD_TOOL_" + "Y".repeat(8000);
            messages.add(buildAssistantWithTool("asst_" + i, "search", toolOutput, 1000L + i));
        }
        return messages;
    }

    private ChatMessage buildAssistantWithTool(String id, String toolName, String output, long createdAt) {
        MessageInfo info = MessageInfo.infoBuilder()
                .type(MessageInfo.MessageType.ASSISTANT)
                .id(id).sessionId(SESSION_ID)
                .createdAt(createdAt).updatedAt(createdAt).build();
        MessagePart toolPart = MessagePart.builder()
                .type(MsgPartType.TOOL)
                .id("part-" + id).sessionID(SESSION_ID)
                .messageID(id).tool(toolName).callID("call-" + id).build();
        toolPart.setState(ToolState.builder()
                .status(ToolState.ToolStatus.COMPLETED)
                .output(output).build());
        return new ChatMessage(info, List.of(toolPart));
    }
}
