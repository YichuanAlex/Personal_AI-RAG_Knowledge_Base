package com.winning.ihs.agentrt.chat.loop;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MainLoopRunnerGuardTest {

    @Test
    void stopsWhenTailAssistantAlreadyCompleted() {
        ChatMessage user = msg("u1", ChatMsgType.USER, null, null);
        ChatMessage assistantDone = msg("a1", ChatMsgType.ASSISTANT, "u1", "end-turn");

        assertThat(LoopStateHelper.shouldStopForTerminalAssistant(List.of(user, assistantDone))).isTrue();
    }

    @Test
    void doesNotStopWhenTailAssistantRequiresToolCalls() {
        ChatMessage user = msg("u1", ChatMsgType.USER, null, null);
        ChatMessage assistantToolCalls = msg("a1", ChatMsgType.ASSISTANT, "u1", "tool-calls");

        assertThat(LoopStateHelper.shouldStopForTerminalAssistant(List.of(user, assistantToolCalls))).isFalse();
    }

    @Test
    void detectsDanglingTailAssistantWithoutFinish() {
        ChatMessage user = msg("u1", ChatMsgType.USER, null, null);
        ChatMessage danglingAssistant = msg("a1", ChatMsgType.ASSISTANT, "u1", null);

        assertThat(LoopStateHelper.shouldRepairDanglingAssistant(List.of(user, danglingAssistant))).isTrue();
    }

    @Test
    void ignoresDanglingWhenTailIsUser() {
        ChatMessage user = msg("u1", ChatMsgType.USER, null, null);

        assertThat(LoopStateHelper.shouldRepairDanglingAssistant(List.of(user))).isFalse();
    }

    @Test
    void doesNotStopWhenSyntheticUserAwaitingReplyAfterTerminalAssistant() {
        ChatMessage user = msg("u1", ChatMsgType.USER, null, null);
        ChatMessage assistantDone = msg("a1", ChatMsgType.ASSISTANT, "u1", "end-turn");
        ChatMessage syntheticUser = msg("u2", ChatMsgType.USER, null, null);

        assertThat(LoopStateHelper.shouldStopForTerminalAssistant(
                List.of(user, assistantDone, syntheticUser))).isFalse();
    }

    private static ChatMessage msg(String id, ChatMsgType type, String parentId, String finish) {
        MessageInfo info = MessageInfo.builder()
                .id(id)
                .sessionId("ses_test")
                .type(type)
                .parentId(parentId)
                .finish(finish)
                .agent("coordinator")
                .model("glm-5.1")
                .createdAt(System.currentTimeMillis())
                .updatedAt(System.currentTimeMillis())
                .build();
        return new ChatMessage(info, List.of());
    }
}
