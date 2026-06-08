package com.winning.ihs.agentrt.msg.convert;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

import com.winning.ihs.agentrt.msg.core.MessageCreate;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import com.winning.ihs.agentrt.msg.part.ToolState;

/**
    * 验证 MessageConverter 使用统一工具名（不再需要 compat 映射）
    * 工具名现在前后端一致：webfetch, websearch, multiedit, askquestion
 */
class MessageConverterUnifiedToolNameTest {

    @Test
    void shouldUseUnifiedToolNameWhenBuildingModelMessages() {
        ChatMessage assistant = MessageCreate.createAssistantMessage("s1", "m1", "p1");
        MessagePart toolPart = MessagePart.builder()
                .type(MsgPartType.TOOL)
                .id("part_1")
                .sessionID("s1")
                .messageID(assistant.getInfo().getId())
                .callID("call_1")
                .tool("webfetch")
                .state(ToolState.completed(Map.of("url", "https://example.com"), "ok", "", null, System.currentTimeMillis()))
                .build();
        assistant.getParts().add(toolPart);

        List<org.springframework.ai.chat.messages.Message> out = MessageConverter.toModelMessages(List.of(assistant));

        assertThat(out).hasSize(2);
        assertThat(out.get(0)).isInstanceOf(AssistantMessage.class);
        AssistantMessage a = (AssistantMessage) out.get(0);
        assertThat(a.getToolCalls()).hasSize(1);
        assertThat(a.getToolCalls().get(0).name()).isEqualTo("webfetch");

        assertThat(out.get(1)).isInstanceOf(ToolResponseMessage.class);
        ToolResponseMessage tr = (ToolResponseMessage) out.get(1);
        assertThat(tr.getResponses()).hasSize(1);
        assertThat(tr.getResponses().get(0).name()).isEqualTo("webfetch");
    }
}