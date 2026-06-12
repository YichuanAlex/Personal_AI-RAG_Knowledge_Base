package com.winning.ihs.agentrt.chat.loop;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.chat.compact.CompactContext;
import com.winning.ihs.agentrt.chat.compact.CompactService;
import com.winning.ihs.agentrt.chat.compact.PipelineResult;
import com.winning.ihs.agentrt.chat.compact.EntryPoint;
import com.winning.ihs.agentrt.chat.state.ProcessorContext;
import com.winning.ihs.agentrt.msg.convert.MessageConverter;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import com.winning.ihs.agentrt.msg.part.ToolState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * SessionProcessor 压缩集成测试 — 验证 POST_CHECK 后 aiMessages 重建（A3）。
 */
class SessionProcessorCompactionTest {

    private static final String SESSION_ID = "sess_ai_rebuild";
    private static final String MODEL_ID = "glm-5.1";

    private MessageService originalMessageService;
    private CompactService originalCompactService;
    private GlobalBus originalGlobalBus;

    @BeforeEach
    void setUp() {
        originalMessageService = MessageService.INSTANCE;
        originalCompactService = CompactService.INSTANCE;
        originalGlobalBus = GlobalBus.INSTANCE;

        MessageService.INSTANCE = mock(MessageService.class);
        CompactService.INSTANCE = new CompactService();
        GlobalBus.INSTANCE = mock(GlobalBus.class);
    }

    @AfterEach
    void tearDown() {
        CompactService.INSTANCE.clear(SESSION_ID);
        MessageService.INSTANCE = originalMessageService;
        CompactService.INSTANCE = originalCompactService;
        GlobalBus.INSTANCE = originalGlobalBus;
    }

    @Test
    void rebuildAiMessagesAfterCompaction_usesCompactViewAndExcludesCurrentAssistant() throws Exception {
        ChatMessage userMsg = buildUserMessage("user_1", "用户问题");
        ChatMessage oldAssistant = buildAssistantWithTool("asst_old", "search", "OLD_TOOL_OUTPUT_" + "X".repeat(5000));
        ChatMessage currentAssistant = buildAssistantWithTool("asst_current", "read", "CURRENT_TOOL_OUTPUT");

        List<ChatMessage> originals = List.of(userMsg, oldAssistant, currentAssistant);
        when(MessageService.INSTANCE.getMessages(SESSION_ID)).thenReturn(originals);

        // 模拟压缩结果：仅保留 user + 摘要，lastOriginal 落在 user_1
        ChatMessage compactSummary = buildCompactSummary("已压缩的历史摘要");
        List<ChatMessage> compactMessages = List.of(userMsg, compactSummary);
        PipelineResult pipelineResult = new PipelineResult(compactMessages, 4, EntryPoint.POST_CHECK,
                10_000, false, null, null, false);
        CompactContext ctx = CompactContext.fromPipelineResult(pipelineResult, compactMessages);
        CompactService.INSTANCE.save(SESSION_ID, ctx);

        // 压缩前 aiMessages：system + 完整原始对话（含当前 assistant）
        List<Message> oldAiMessages = new ArrayList<>();
        oldAiMessages.add(new SystemMessage("系统提示与记忆预加载"));
        oldAiMessages.addAll(MessageConverter.toModelMessages(originals));

        ProcessorContext processorCtx = new ProcessorContext(
                currentAssistant, SESSION_ID, MODEL_ID, "wxp-dashscope", GlobalBus.INSTANCE);

        List<Message> rebuilt = invokeRebuild(oldAiMessages, SESSION_ID, processorCtx);

        // 保留 system 段
        assertTrue(rebuilt.stream().anyMatch(SystemMessage.class::isInstance));
        // 对话段来自 CompactService，不应包含压缩前旧 assistant 的长工具输出
        String rebuiltText = concatMessageText(rebuilt);
        assertFalse(rebuiltText.contains("OLD_TOOL_OUTPUT_"),
                "重建后应使用压缩视图，不含旧 assistant 的完整工具输出");
        assertFalse(rebuiltText.contains("CURRENT_TOOL_OUTPUT"),
                "重建后应排除当前进行中的 assistant 消息");
        assertTrue(rebuiltText.contains("已压缩的历史摘要"),
                "重建后应包含 CompactService 中的摘要内容");
        assertTrue(rebuiltText.contains("用户问题"));

        // 重建后消息数应少于压缩前（去掉当前 assistant + 旧工具膨胀）
        assertTrue(rebuilt.size() < oldAiMessages.size(),
                "压缩重建后 aiMessages 应比压缩前更短");
    }

    @SuppressWarnings("unchecked")
    private List<Message> invokeRebuild(List<Message> oldAiMessages, String sessionId,
                                        ProcessorContext ctx) throws Exception {
        Method method = SessionProcessor.class.getDeclaredMethod(
                "rebuildAiMessagesAfterCompaction", List.class, String.class, ProcessorContext.class);
        method.setAccessible(true);
        return (List<Message>) method.invoke(null, oldAiMessages, sessionId, ctx);
    }

    private String concatMessageText(List<Message> messages) {
        StringBuilder sb = new StringBuilder();
        for (Message m : messages) {
            if (m instanceof UserMessage um) {
                sb.append(um.getText());
            } else if (m instanceof SystemMessage sm) {
                sb.append(sm.getText());
            }
        }
        return sb.toString();
    }

    private ChatMessage buildUserMessage(String id, String text) {
        MessageInfo info = MessageInfo.infoBuilder()
                .type(MessageInfo.MessageType.USER)
                .id(id).sessionId(SESSION_ID)
                .createdAt(1000L).updatedAt(1000L).build();
        MessagePart part = MessagePart.builder()
                .type(MsgPartType.TEXT)
                .id("part-" + id).sessionID(SESSION_ID)
                .messageID(id).text(text).build();
        return new ChatMessage(info, List.of(part));
    }

    private ChatMessage buildAssistantWithTool(String id, String toolName, String output) {
        MessageInfo info = MessageInfo.infoBuilder()
                .type(MessageInfo.MessageType.ASSISTANT)
                .id(id).sessionId(SESSION_ID)
                .createdAt(2000L).updatedAt(2000L).build();
        MessagePart toolPart = MessagePart.builder()
                .type(MsgPartType.TOOL)
                .id("part-tool-" + id).sessionID(SESSION_ID)
                .messageID(id).tool(toolName).callID("call-" + id).build();
        toolPart.setState(ToolState.builder()
                .status(ToolState.ToolStatus.COMPLETED)
                .output(output).build());
        return new ChatMessage(info, List.of(toolPart));
    }

    private ChatMessage buildCompactSummary(String summaryText) {
        MessageInfo info = MessageInfo.infoBuilder()
                .type(MessageInfo.MessageType.SYSTEM)
                .id("compact_summary").sessionId(SESSION_ID)
                .createdAt(3000L).updatedAt(3000L).build();
        MessagePart part = MessagePart.builder()
                .type(MsgPartType.COMPACT)
                .id("part-compact").sessionID(SESSION_ID)
                .messageID("compact_summary")
                .text(summaryText).synthetic(true).build();
        return new ChatMessage(info, List.of(part));
    }
}
