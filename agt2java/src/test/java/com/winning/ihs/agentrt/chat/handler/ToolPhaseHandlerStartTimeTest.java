package com.winning.ihs.agentrt.chat.handler;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.chat.state.ProcessorContext;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import com.winning.ihs.agentrt.msg.part.ToolState;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ToolPhaseHandlerStartTimeTest {

    @BeforeEach
    void initBus() {
        if (GlobalBus.INSTANCE == null) {
            GlobalBus.INSTANCE = new GlobalBus();
        }
    }

    private ProcessorContext newCtx() {
        MessageInfo info = new MessageInfo();
        info.setId("msg_test");
        info.setSessionId("ses_test");
        ChatMessage msg = ChatMessage.builder().info(info).build();
        return new ProcessorContext(msg, "ses_test", "glm-5.1", "wxp-dashscope", GlobalBus.INSTANCE);
    }

    @Test
    void pendingThenEndShouldPreserveStartTime() {
        ProcessorContext ctx = newCtx();
        String callId = "call_write_1";
        ctx.getOrCreateToolCall(callId, "write");

        ToolPhaseHandler.handle(
                ToolPhaseEvent.of(
                        StreamPhase.START,
                        callId,
                        "write",
                        "{\"filePath\":\"a.md\",\"content\":\"hi",
                        Map.of("filePath", "a.md", "content", "hi"),
                        "ses_test",
                        "msg_test",
                        true
                ),
                ctx
        );

        MessagePart pending = ctx.getToolcalls().get(callId);
        assertThat(pending.getState().getStatus()).isEqualTo(ToolState.ToolStatus.PENDING);
        Long pendingStart = pending.getState().getStartTime();
        assertThat(pendingStart).isNotNull();

        ToolPhaseHandler.handle(
                ToolPhaseEvent.of(
                        StreamPhase.END,
                        callId,
                        "write",
                        "{\"filePath\":\"a.md\",\"content\":\"hello\"}",
                        Map.of("filePath", "a.md", "content", "hello"),
                        "ses_test",
                        "msg_test",
                        true
                ),
                ctx
        );

        MessagePart running = ctx.getToolcalls().get(callId);
        assertThat(running.getState().getStatus()).isEqualTo(ToolState.ToolStatus.RUNNING);
        assertThat(running.getState().getStartTime()).isEqualTo(pendingStart);
    }

    @Test
    void deltaAfterRunningShouldNotDowngradeToPending() {
        ProcessorContext ctx = newCtx();
        String callId = "call_write_2";
        ctx.getOrCreateToolCall(callId, "write");

        ToolPhaseHandler.handle(
                ToolPhaseEvent.of(
                        StreamPhase.END,
                        callId,
                        "write",
                        "{\"filePath\":\"a.md\",\"content\":\"x\"}",
                        Map.of("filePath", "a.md", "content", "x"),
                        "ses_test",
                        "msg_test",
                        true
                ),
                ctx
        );

        ToolPhaseHandler.handle(
                ToolPhaseEvent.of(
                        StreamPhase.DELTA,
                        callId,
                        "write",
                        "{\"filePath\":\"a.md\",\"content\":\"xy\"}",
                        Map.of("filePath", "a.md", "content", "xy"),
                        "ses_test",
                        "msg_test",
                        true
                ),
                ctx
        );

        MessagePart part = ctx.getToolcalls().get(callId);
        assertThat(part.getState().getStatus()).isEqualTo(ToolState.ToolStatus.RUNNING);
        assertThat(part.getState().getInput()).containsEntry("content", "xy");
    }

    @Test
    void finalizeOpenToolCallsPromotesPendingToRunning() {
        ProcessorContext ctx = newCtx();
        String callId = "call_write_3";
        MessagePart part = MessagePart.builder()
                .type(MsgPartType.TOOL)
                .id("prt_1")
                .sessionID("ses_test")
                .messageID("msg_test")
                .callID(callId)
                .tool("write")
                .state(ToolState.pending(
                        Map.of("filePath", "a.md", "content", "body"),
                        "{\"filePath\":\"a.md\",\"content\":\"body\"}"))
                .build();
        ctx.updateToolCall(callId, part);

        ToolChunkHandler.finalizeOpenToolCalls(ctx, "ses_test", "msg_test");

        MessagePart running = ctx.getToolcalls().get(callId);
        assertThat(running.getState().getStatus()).isEqualTo(ToolState.ToolStatus.RUNNING);
        assertThat(running.getState().getStartTime()).isNotNull();
    }
}
