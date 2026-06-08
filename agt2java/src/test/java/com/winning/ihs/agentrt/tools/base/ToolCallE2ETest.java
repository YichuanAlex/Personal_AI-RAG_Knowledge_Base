package com.winning.ihs.agentrt.tools.base;

import com.winning.ihs.agentrt.chat.handler.ToolCallHandler;
import com.winning.ihs.agentrt.msg.core.MessageCreate;
import com.winning.ihs.agentrt.msg.part.ToolState;
import org.junit.jupiter.api.*;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.MsgPartType;

/**
    * CP3b — Step 3: 工具调用端到端验证
    * 测试 ToolCallHandler 的工具调用处理和 doom-loop 检测机制
    * 不依赖数据库或 LLM API，使用纯单元测试验证核心逻辑
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ToolCallE2ETest {

    private final ToolCallHandler handler = new ToolCallHandler();

    @Test
    @Order(1)
    @DisplayName("doom-loop 检测：同一工具相同输入连续调用 3 次应触发检测")
    void doomLoopDetectionShouldTriggerAfterThreeIdenticalCalls() {
        // 创建 assistant message 并添加 3 个相同的 bash tool 调用
        ChatMessage msg = MessageCreate.createAssistantMessage("test-session", "test-model", "test-provider");

        Map<String, Object> input = Map.of("command", "echo test");
        long startTime = System.currentTimeMillis();

        for (int i = 0; i < 3; i++) {
            msg.getParts().add(MessagePart.builder()
                    .type(MsgPartType.TOOL)
                    .id("part_" + i)
                    .sessionID("test-session")
                    .messageID(msg.getInfo().getId())
                    .callID("call_" + i)
                    .tool("bash")
                    .state(ToolState.completed(input, "test output", "", null, startTime))
                    .build());
        }

        boolean isDoomLoop = handler.isSameToolAndInput(msg, "bash", input);
        assertThat(isDoomLoop).isTrue();
    }

    @Test
    @Order(2)
    @DisplayName("doom-loop 检测：相同工具但不同输入不应触发检测")
    void differentInputShouldNotTriggerDoomLoop() {
        ChatMessage msg = MessageCreate.createAssistantMessage("test-session", "test-model", "test-provider");

        long startTime = System.currentTimeMillis();

        // 3 次调用，每次命令不同
        msg.getParts().add(MessagePart.builder()
                .type(MsgPartType.TOOL)
                .id("part_0")
                .sessionID("test-session")
                .messageID(msg.getInfo().getId())
                .callID("call_0")
                .tool("bash")
                .state(ToolState.completed(Map.of("command", "echo hello"), "output1", "", null, startTime))
                .build());

        msg.getParts().add(MessagePart.builder()
                .type(MsgPartType.TOOL)
                .id("part_1")
                .sessionID("test-session")
                .messageID(msg.getInfo().getId())
                .callID("call_1")
                .tool("bash")
                .state(ToolState.completed(Map.of("command", "echo world"), "output2", "", null, startTime))
                .build());

        msg.getParts().add(MessagePart.builder()
                .type(MsgPartType.TOOL)
                .id("part_2")
                .sessionID("test-session")
                .messageID(msg.getInfo().getId())
                .callID("call_2")
                .tool("bash")
                .state(ToolState.completed(Map.of("command", "echo test"), "output3", "", null, startTime))
                .build());

        Map<String, Object> currentInput = Map.of("command", "echo test");
        boolean isDoomLoop = handler.isSameToolAndInput(msg, "bash", currentInput);
        assertThat(isDoomLoop).isFalse();
    }

    @Test
    @Order(3)
    @DisplayName("doom-loop 检测：少于 3 次调用不应触发检测")
    void lessThanThreeCallsShouldNotTriggerDoomLoop() {
        ChatMessage msg = MessageCreate.createAssistantMessage("test-session", "test-model", "test-provider");

        Map<String, Object> input = Map.of("command", "echo test");
        long startTime = System.currentTimeMillis();

        // Only 2 calls
        msg.getParts().add(MessagePart.builder()
                .type(MsgPartType.TOOL)
                .id("part_0")
                .sessionID("test-session")
                .messageID(msg.getInfo().getId())
                .callID("call_0")
                .tool("bash")
                .state(ToolState.completed(input, "output1", "", null, startTime))
                .build());

        msg.getParts().add(MessagePart.builder()
                .type(MsgPartType.TOOL)
                .id("part_1")
                .sessionID("test-session")
                .messageID(msg.getInfo().getId())
                .callID("call_1")
                .tool("bash")
                .state(ToolState.completed(input, "output2", "", null, startTime))
                .build());

        boolean isDoomLoop = handler.isSameToolAndInput(msg, "bash", input);
        assertThat(isDoomLoop).isFalse();
    }

    @Test
    @Order(4)
    @DisplayName("doom-loop 检测：不同工具不应触发检测")
    void differentToolsShouldNotTriggerDoomLoop() {
        ChatMessage msg = MessageCreate.createAssistantMessage("test-session", "test-model", "test-provider");

        long startTime = System.currentTimeMillis();

        msg.getParts().add(MessagePart.builder()
                .type(MsgPartType.TOOL)
                .id("part_0")
                .sessionID("test-session")
                .messageID(msg.getInfo().getId())
                .callID("call_0")
                .tool("bash")
                .state(ToolState.completed(Map.of("command", "echo test"), "output1", "", null, startTime))
                .build());

        msg.getParts().add(MessagePart.builder()
                .type(MsgPartType.TOOL)
                .id("part_1")
                .sessionID("test-session")
                .messageID(msg.getInfo().getId())
                .callID("call_1")
                .tool("read")
                .state(ToolState.completed(Map.of("path", "/tmp/test"), "output2", "", null, startTime))
                .build());

        msg.getParts().add(MessagePart.builder()
                .type(MsgPartType.TOOL)
                .id("part_2")
                .sessionID("test-session")
                .messageID(msg.getInfo().getId())
                .callID("call_2")
                .tool("bash")
                .state(ToolState.completed(Map.of("command", "echo test"), "output3", "", null, startTime))
                .build());

        boolean isDoomLoop = handler.isSameToolAndInput(msg, "bash", Map.of("command", "echo test"));
        assertThat(isDoomLoop).isFalse();
    }

    @Test
    @Order(5)
    @DisplayName("doom-loop 检测：PENDING 状态不应计入检测")
    void pendingStateShouldNotCountInDoomLoopCheck() {
        ChatMessage msg = MessageCreate.createAssistantMessage("test-session", "test-model", "test-provider");

        Map<String, Object> input = Map.of("command", "echo test");
        long startTime = System.currentTimeMillis();

        // Mix of completed and pending
        msg.getParts().add(MessagePart.builder()
                .type(MsgPartType.TOOL)
                .id("part_0")
                .sessionID("test-session")
                .messageID(msg.getInfo().getId())
                .callID("call_0")
                .tool("bash")
                .state(ToolState.completed(input, "output1", "", null, startTime))
                .build());

        msg.getParts().add(MessagePart.builder()
                .type(MsgPartType.TOOL)
                .id("part_1")
                .sessionID("test-session")
                .messageID(msg.getInfo().getId())
                .callID("call_1")
                .tool("bash")
                .state(ToolState.pending(input, ""))
                .build());

        msg.getParts().add(MessagePart.builder()
                .type(MsgPartType.TOOL)
                .id("part_2")
                .sessionID("test-session")
                .messageID(msg.getInfo().getId())
                .callID("call_2")
                .tool("bash")
                .state(ToolState.completed(input, "output3", "", null, startTime))
                .build());

        boolean isDoomLoop = handler.isSameToolAndInput(msg, "bash", input);
        assertThat(isDoomLoop).isFalse();
    }
}
