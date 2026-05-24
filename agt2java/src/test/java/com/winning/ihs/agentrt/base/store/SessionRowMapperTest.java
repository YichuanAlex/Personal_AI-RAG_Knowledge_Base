package com.winning.ihs.agentrt.base.store;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.model.Session;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import com.winning.ihs.agentrt.msg.part.ToolState;
import com.winning.ihs.agentrt.msg.token.CacheTokens;
import com.winning.ihs.agentrt.msg.token.TokenUsage;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class SessionRowMapperTest {

    @Test
    void messageRoundTrip() {
        MessageInfo info = MessageInfo.infoBuilder()
                .type(MessageInfo.MessageType.ASSISTANT)
                .id("msg_1")
                .sessionId("ses_1")
                .parentId("msg_u")
                .createdAt(1000L)
                .updatedAt(2000L)
                .modelID("glm-5.1")
                .providerID("wxp-dashscope")
                .agent("coordinator")
                .finish("end-turn")
                .tokens(TokenUsage.builder().input(1).output(2).reasoning(0)
                        .cache(CacheTokens.builder().read(0).write(0).build()).build())
                .cost(0.01)
                .build();
        String data = SessionRowMapper.messageInfoToDataJson(info);
        MessageInfo restored = SessionRowMapper.messageRowToInfo("msg_1", "ses_1", "2026-05-19 12:00:00", data);
        assertThat(restored.getModelID()).isEqualTo("glm-5.1");
        assertThat(restored.getFinish()).isEqualTo("end-turn");
        assertThat(restored.getTokens().getInput()).isEqualTo(1);
        assertThat(restored.getTokens().getOutput()).isEqualTo(2);
    }

    @Test
    void toolPartRoundTrip() {
        MessagePart part = MessagePart.builder()
                .type(MsgPartType.TOOL)
                .id("prt_1")
                .sessionID("ses_1")
                .messageID("msg_1")
                .tool("mcp_status")
                .callID("call_1")
                .state(ToolState.completed(Map.of(), "ok", "", Map.of("kind", "mcp"), 1L))
                .metadata(Map.of("kind", "mcp", "mcpServer", "mdt-clinical"))
                .build();
        String data = SessionRowMapper.partToDataJson(part);
        MessagePart restored = SessionRowMapper.partRowToPart("prt_1", "msg_1", "ses_1", data);
        assertThat(restored.getTool()).isEqualTo("mcp_status");
        assertThat(restored.getState().getStatus()).isEqualTo(ToolState.ToolStatus.COMPLETED);
        assertThat(restored.getState().getOutput()).isEqualTo("ok");
        assertThat(restored.getMetadata()).containsEntry("kind", "mcp");
    }

    @Test
    void sessionDataShouldContainDefaultFields() {
        Session session = new Session();
        session.setId("ses_abc123");
        String data = SessionRowMapper.sessionToDataJson(session);
        assertThat(data).isNotBlank();
        assertThat(data).contains("\"slug\"");
        assertThat(data).contains("\"version\":\"0.1.0-SNAPSHOT\"");
    }
}
