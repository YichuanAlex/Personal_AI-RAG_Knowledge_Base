package com.winning.ihs.agentrt.chat.compact;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.core.config.CompactionConfig;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import com.winning.ihs.agentrt.msg.part.ToolState;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * L1ToolBudgetHandler 测试类 — 覆盖工具预算截断的所有场景。
 */
class L1ToolBudgetHandlerTest {

    private L1ToolBudgetHandler handler;
    private CompactionConfig defaultConfig;

    @BeforeEach
    void setUp() {
        handler = new L1ToolBudgetHandler();
        defaultConfig = new CompactionConfig();
    }

    // ==== 辅助方法 ====

    private ChatMessage buildTextMessage(MessageInfo.MessageType type, String text) {
        MessageInfo info = MessageInfo.infoBuilder()
                .type(type)
                .id("msg_" + System.nanoTime()).sessionId("sess_test")
                .createdAt(System.currentTimeMillis())
                .updatedAt(System.currentTimeMillis()).build();
        MessagePart part = MessagePart.builder()
                .type(MsgPartType.TEXT)
                .id("part_" + System.nanoTime()).sessionID("sess_test")
                .messageID("msg_" + System.nanoTime()).text(text).build();
        return new ChatMessage(info, List.of(part));
    }

    private ChatMessage buildToolMessage(String toolName, String output) {
        MessageInfo info = MessageInfo.infoBuilder()
                .type(MessageInfo.MessageType.ASSISTANT)
                .id("msg_tool_" + System.nanoTime()).sessionId("sess_test")
                .createdAt(System.currentTimeMillis())
                .updatedAt(System.currentTimeMillis()).build();
        MessagePart toolPart = MessagePart.builder()
                .type(MsgPartType.TOOL)
                .id("part_tool_" + System.nanoTime()).sessionID("sess_test")
                .messageID("msg_tool_" + System.nanoTime())
                .tool(toolName).callID("call_" + System.nanoTime()).build();
        ToolState state = ToolState.builder()
                .status(ToolState.ToolStatus.COMPLETED)
                .output(output).build();
        toolPart.setState(state);
        return new ChatMessage(info, List.of(toolPart));
    }

    private ChatMessage buildMixedMessage(MessageInfo.MessageType type, String text, String toolName, String output) {
        MessageInfo info = MessageInfo.infoBuilder()
                .type(type)
                .id("msg_mixed_" + System.nanoTime()).sessionId("sess_test")
                .createdAt(System.currentTimeMillis())
                .updatedAt(System.currentTimeMillis()).build();
        MessagePart textPart = MessagePart.builder()
                .type(MsgPartType.TEXT)
                .id("part_txt_" + System.nanoTime()).sessionID("sess_test")
                .messageID("msg_mixed_" + System.nanoTime()).text(text).build();
        MessagePart toolPart = MessagePart.builder()
                .type(MsgPartType.TOOL)
                .id("part_tool_" + System.nanoTime()).sessionID("sess_test")
                .messageID("msg_mixed_" + System.nanoTime())
                .tool(toolName).callID("call_" + System.nanoTime()).build();
        ToolState state = ToolState.builder()
                .status(ToolState.ToolStatus.COMPLETED)
                .output(output).build();
        toolPart.setState(state);
        return new ChatMessage(info, List.of(textPart, toolPart));
    }

    // ==== 1. null 和空输入 ====

    @Test
    void execute_nullMessages_returnsEmptyList() {
        List<ChatMessage> result = handler.execute(null, defaultConfig);
        assertNotNull(result);
        assertTrue(result.isEmpty());
    }

    @Test
    void execute_emptyMessages_returnsEmptyList() {
        List<ChatMessage> result = handler.execute(new ArrayList<>(), defaultConfig);
        assertNotNull(result);
        assertTrue(result.isEmpty());
    }

    @Test
    void execute_nullConfig_returnsOriginalMessages() {
        List<ChatMessage> messages = List.of(buildTextMessage(MessageInfo.MessageType.USER, "hello"));
        List<ChatMessage> result = handler.execute(messages, null);
        assertEquals(messages, result);
    }

    // ==== 2. 无工具结果的消息 ====

    @Test
    void execute_noToolParts_returnsUnchanged() {
        List<ChatMessage> messages = List.of(
                buildTextMessage(MessageInfo.MessageType.USER, "用户消息"),
                buildTextMessage(MessageInfo.MessageType.ASSISTANT, "助手回复"));

        List<ChatMessage> result = handler.execute(messages, defaultConfig);

        assertEquals(2, result.size());
        assertEquals(messages, result);
    }

    @Test
    void execute_messageWithNullParts_returnsSameMessage() {
        MessageInfo info = MessageInfo.infoBuilder()
                .type(MessageInfo.MessageType.USER)
                .id("msg_null_parts").sessionId("sess_test")
                .createdAt(System.currentTimeMillis())
                .updatedAt(System.currentTimeMillis()).build();
        ChatMessage msg = new ChatMessage(info, null);

        List<ChatMessage> result = handler.execute(List.of(msg), defaultConfig);
        assertEquals(1, result.size());
        assertEquals(msg, result.get(0));
    }

    // ==== 3. 超长工具结果截断 ====

    @Test
    void execute_largeToolOutput_truncatesToMaxResultRatio() {
        CompactionConfig.ToolBudgetConfig budgetConfig = defaultConfig.getToolBudget();
        int maxResultChars = budgetConfig.getMaxResultChars();
        double maxResultRatio = budgetConfig.getMaxResultRatio();
        int modelTokenLimit = 128000;
        int maxAllowedChars = Math.min(maxResultChars,
                (int) (modelTokenLimit * maxResultRatio * 4));

        // 生成超过窗口比例红线的工具结果
        String hugeOutput = "A".repeat(maxAllowedChars + 1000);
        List<ChatMessage> messages = List.of(buildToolMessage("search", hugeOutput));

        List<ChatMessage> result = handler.execute(messages, defaultConfig, modelTokenLimit);

        assertEquals(1, result.size());
        ChatMessage resultMsg = result.get(0);
        MessagePart toolPart = resultMsg.getParts().get(0);

        assertTrue(toolPart.getState().getOutput().contains("truncated"));
        assertTrue(toolPart.getState().getOutput().length() > maxAllowedChars);
        assertTrue(toolPart.getState().getOutput().startsWith(hugeOutput.substring(0, maxAllowedChars)));
    }

    @Test
    void execute_smallToolOutput_notTruncated() {
        // 小于 maxResultChars 的工具结果不应被截断
        String smallOutput = "This is a small tool result";
        List<ChatMessage> messages = List.of(buildToolMessage("calculator", smallOutput));

        List<ChatMessage> result = handler.execute(messages, defaultConfig);

        assertEquals(1, result.size());
        MessagePart toolPart = result.get(0).getParts().get(0);
        assertFalse(toolPart.getState().getOutput().contains("truncated"));
        assertEquals(smallOutput, toolPart.getState().getOutput());
    }

    @Test
    void execute_exactMaxAllowedChars_notTruncated() {
        int modelTokenLimit = 128000;
        double maxResultRatio = defaultConfig.getToolBudget().getMaxResultRatio();
        int maxAllowedChars = Math.min(defaultConfig.getToolBudget().getMaxResultChars(),
                (int) (modelTokenLimit * maxResultRatio * 4));
        String exactOutput = "B".repeat(maxAllowedChars);
        List<ChatMessage> messages = List.of(buildToolMessage("exact", exactOutput));

        List<ChatMessage> result = handler.execute(messages, defaultConfig, modelTokenLimit);

        assertFalse(result.get(0).getParts().get(0).getState().getOutput().contains("truncated"));
    }

    // ==== 4. 受保护工具 ====

    @Test
    void execute_protectedTool_notTruncatedEvenIfLarge() {
        Set<String> protectedTools = defaultConfig.getToolBudget().getProtectedTools();
        // 使用 protectedTools 中的一个工具名
        String protectedToolName = protectedTools.iterator().next();
        int maxResultChars = defaultConfig.getToolBudget().getMaxResultChars();
        String hugeOutput = "C".repeat(maxResultChars + 5000);

        List<ChatMessage> messages = List.of(buildToolMessage(protectedToolName, hugeOutput));

        List<ChatMessage> result = handler.execute(messages, defaultConfig);

        assertEquals(1, result.size());
        MessagePart toolPart = result.get(0).getParts().get(0);
        assertFalse(toolPart.getState().getOutput().contains("truncated"));
        assertEquals(hugeOutput, toolPart.getState().getOutput());
    }

    @Test
    void execute_mixedProtectedAndUnprotected_onlyUnprotectedTruncated() {
        Set<String> protectedTools = defaultConfig.getToolBudget().getProtectedTools();
        String protectedToolName = protectedTools.iterator().next();
        int maxResultChars = defaultConfig.getToolBudget().getMaxResultChars();

        String hugeOutput = "D".repeat(maxResultChars + 5000);

        List<ChatMessage> messages = List.of(
                buildToolMessage("search", hugeOutput),      // 非保护，应截断
                buildToolMessage(protectedToolName, hugeOutput)); // 受保护，不截断

        List<ChatMessage> result = handler.execute(messages, defaultConfig);

        // 第一个工具结果（非保护）应被截断
        assertTrue(result.get(0).getParts().get(0).getState().getOutput().contains("truncated"));

        // 第二个工具结果（受保护）不应被截断
        assertFalse(result.get(1).getParts().get(0).getState().getOutput().contains("truncated"));
        assertEquals(hugeOutput, result.get(1).getParts().get(0).getState().getOutput());
    }

    // ==== 5. 混合消息（文本+工具） ====

    @Test
    void execute_mixedTextAndTool_onlyToolTruncated() {
        int maxResultChars = defaultConfig.getToolBudget().getMaxResultChars();
        String hugeOutput = "E".repeat(maxResultChars + 2000);

        List<ChatMessage> messages = List.of(
                buildMixedMessage(MessageInfo.MessageType.ASSISTANT, "这是回复文本", "search", hugeOutput));

        List<ChatMessage> result = handler.execute(messages, defaultConfig);

        assertEquals(1, result.size());
        ChatMessage resultMsg = result.get(0);

        // 文本部分应不变
        boolean textPreserved = false;
        boolean toolTruncated = false;
        for (MessagePart part : resultMsg.getParts()) {
            if (part.getType() == MsgPartType.TEXT) {
                assertEquals("这是回复文本", part.getText());
                textPreserved = true;
            }
            if (part.getType() == MsgPartType.TOOL && part.getState() != null) {
                assertTrue(part.getState().getOutput().contains("truncated"));
                toolTruncated = true;
            }
        }
        assertTrue(textPreserved);
        assertTrue(toolTruncated);
    }

    // ==== 6. null 工具名 ====

    @Test
    void execute_nullToolName_withLargeOutput_truncates() {
        int maxResultChars = defaultConfig.getToolBudget().getMaxResultChars();
        String hugeOutput = "F".repeat(maxResultChars + 2000);

        MessageInfo info = MessageInfo.infoBuilder()
                .type(MessageInfo.MessageType.ASSISTANT)
                .id("msg_null_tool").sessionId("sess_test")
                .createdAt(System.currentTimeMillis())
                .updatedAt(System.currentTimeMillis()).build();
        MessagePart toolPart = MessagePart.builder()
                .type(MsgPartType.TOOL)
                .id("part_null_tool").sessionID("sess_test")
                .messageID("msg_null_tool")
                .tool(null).callID("call_null").build();
        ToolState state = ToolState.builder()
                .status(ToolState.ToolStatus.COMPLETED)
                .output(hugeOutput).build();
        toolPart.setState(state);

        List<ChatMessage> messages = List.of(new ChatMessage(info, List.of(toolPart)));
        List<ChatMessage> result = handler.execute(messages, defaultConfig);

        // null 工具名不在 protectedTools 中，应被截断
        assertTrue(result.get(0).getParts().get(0).getState().getOutput().contains("truncated"));
    }

    // ==== 7. null 工具状态 ====

    @Test
    void execute_toolPartWithNullState_notModified() {
        MessageInfo info = MessageInfo.infoBuilder()
                .type(MessageInfo.MessageType.ASSISTANT)
                .id("msg_no_state").sessionId("sess_test")
                .createdAt(System.currentTimeMillis())
                .updatedAt(System.currentTimeMillis()).build();
        MessagePart toolPart = MessagePart.builder()
                .type(MsgPartType.TOOL)
                .id("part_no_state").sessionID("sess_test")
                .messageID("msg_no_state")
                .tool("search").callID("call_no_state").build();
        // state 为 null

        List<ChatMessage> messages = List.of(new ChatMessage(info, List.of(toolPart)));
        List<ChatMessage> result = handler.execute(messages, defaultConfig);

        assertEquals(1, result.size());
        assertEquals(messages.get(0), result.get(0));
    }

    // ==== 8. null 工具输出 ====

    @Test
    void execute_toolStateWithNullOutput_notTruncated() {
        MessageInfo info = MessageInfo.infoBuilder()
                .type(MessageInfo.MessageType.ASSISTANT)
                .id("msg_null_output").sessionId("sess_test")
                .createdAt(System.currentTimeMillis())
                .updatedAt(System.currentTimeMillis()).build();
        MessagePart toolPart = MessagePart.builder()
                .type(MsgPartType.TOOL)
                .id("part_null_output").sessionID("sess_test")
                .messageID("msg_null_output")
                .tool("search").callID("call_null_output").build();
        ToolState state = ToolState.builder()
                .status(ToolState.ToolStatus.COMPLETED)
                .output(null).build();
        toolPart.setState(state);

        List<ChatMessage> messages = List.of(new ChatMessage(info, List.of(toolPart)));
        List<ChatMessage> result = handler.execute(messages, defaultConfig);

        assertEquals(1, result.size());
        assertEquals(messages.get(0), result.get(0));
    }

    // ==== 9. 多条消息 ====

    @Test
    void execute_multipleMessages_withAndWithoutTools_allProcessed() {
        int maxResultChars = defaultConfig.getToolBudget().getMaxResultChars();
        String hugeOutput = "G".repeat(maxResultChars + 3000);

        List<ChatMessage> messages = List.of(
                buildTextMessage(MessageInfo.MessageType.USER, "用户查询"),
                buildToolMessage("search", hugeOutput),
                buildTextMessage(MessageInfo.MessageType.ASSISTANT, "助手回复"),
                buildToolMessage("calculator", "small result"));

        List<ChatMessage> result = handler.execute(messages, defaultConfig);

        assertEquals(4, result.size());
        // 第2条（search）应被截断
        assertTrue(result.get(1).getParts().get(0).getState().getOutput().contains("truncated"));
        // 第4条（calculator）不应被截断
        assertFalse(result.get(3).getParts().get(0).getState().getOutput().contains("truncated"));
    }

    // ==== 10. ToolState 其他字段保留 ====

    @Test
    void execute_truncatedToolState_preservesOtherFields() {
        int maxResultChars = defaultConfig.getToolBudget().getMaxResultChars();
        String hugeOutput = "H".repeat(maxResultChars + 2000);

        MessageInfo info = MessageInfo.infoBuilder()
                .type(MessageInfo.MessageType.ASSISTANT)
                .id("msg_full_state").sessionId("sess_test")
                .createdAt(System.currentTimeMillis())
                .updatedAt(System.currentTimeMillis()).build();
        MessagePart toolPart = MessagePart.builder()
                .type(MsgPartType.TOOL)
                .id("part_full_state").sessionID("sess_test")
                .messageID("msg_full_state")
                .tool("search").callID("call_full_state").build();
        ToolState originalState = ToolState.builder()
                .status(ToolState.ToolStatus.COMPLETED)
                .input(java.util.Map.of("query", "test"))
                .raw("{\"query\":\"test\"}")
                .output(hugeOutput)
                .title("Search Results")
                .metadata(java.util.Map.of("source", "web"))
                .error(null)
                .startTime(1000L)
                .endTime(2000L)
                .build();
        toolPart.setState(originalState);

        List<ChatMessage> messages = List.of(new ChatMessage(info, List.of(toolPart)));
        List<ChatMessage> result = handler.execute(messages, defaultConfig);

        ToolState newState = result.get(0).getParts().get(0).getState();
        assertEquals(ToolState.ToolStatus.COMPLETED, newState.getStatus());
        assertEquals(java.util.Map.of("query", "test"), newState.getInput());
        assertEquals("{\"query\":\"test\"}", newState.getRaw());
        assertEquals("Search Results", newState.getTitle());
        assertEquals(java.util.Map.of("source", "web"), newState.getMetadata());
        assertEquals(1000L, newState.getStartTime());
        assertEquals(2000L, newState.getEndTime());
        assertTrue(newState.getOutput().contains("truncated"));
    }
}