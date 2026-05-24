package com.winning.ihs.agentrt.chat.plan;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import com.winning.ihs.agentrt.msg.part.ToolState;
import com.winning.ihs.agentrt.sess.content.SessionTodo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;

import static org.assertj.core.api.Assertions.assertThat;

class PlanTurnGuardTest {

    @AfterEach
    void tearDown() {
        SessionTodo.getTodoStore().clear();
    }

    @Test
    void allTodosCompletedWhenEveryItemDone() {
        SessionTodo.update("session-done", java.util.List.of(
                todo("A", "completed"),
                todo("B", "done")
        ));
        assertThat(PlanTurnGuard.allTodosCompleted("session-done")).isTrue();
    }

    @Test
    void allTodosCompletedFalseWhenPendingRemains() {
        SessionTodo.update("session-pending", java.util.List.of(
                todo("A", "completed"),
                todo("B", "pending")
        ));
        assertThat(PlanTurnGuard.allTodosCompleted("session-pending")).isFalse();
    }

    private static SessionTodo.Info todo(String content, String status) {
        SessionTodo.Info info = new SessionTodo.Info(content);
        info.setStatus(status);
        return info;
    }

    @Test
    void conversationalOnlyMatchesGreeting() {
        assertThat(PlanTurnGuard.isConversationalOnly("你好")).isTrue();
        assertThat(PlanTurnGuard.isConversationalOnly("谢谢！")).isTrue();
    }

    @Test
    void conversationalOnlyRejectsTaskPrompt() {
        assertThat(PlanTurnGuard.isConversationalOnly("帮我生成卫宁健康的投资分析报告")).isFalse();
    }

    @Test
    void conversationalOnlyMatchesIdentityQuestions() {
        assertThat(PlanTurnGuard.isConversationalOnly("你是谁")).isTrue();
        assertThat(PlanTurnGuard.isConversationalOnly("你能做什么？")).isTrue();
        assertThat(PlanTurnGuard.shouldNudgeForTodoList(
                "plan", "你是谁", new ChatMessage(), false, 0)).isFalse();
    }

    @Test
    void shouldNudgeWhenPlanEndsWithoutTodoList() {
        ChatMessage assistant = new ChatMessage();
        assistant.setInfo(new MessageInfo());
        assertThat(PlanTurnGuard.shouldNudgeForTodoList(
                "plan", "请做计划", assistant, false, 0)).isTrue();
    }

    @Test
    void shouldNotNudgeWhenTodoListCompleted() {
        ChatMessage assistant = new ChatMessage();
        assistant.setInfo(new MessageInfo());
        assistant.setParts(new ArrayList<>());
        MessagePart part = MessagePart.toolPartPending(
                "part_1", "ses_1", "msg_1", "call_1", "todo_add");
        ToolState completed = ToolState.completed(
                part.getState().getInput(),
                "{\"todos\":[]}",
                "3 todos",
                java.util.Map.of("todos", java.util.List.of()),
                part.getState().getStartTime());
        part.setState(completed);
        assistant.getParts().add(part);

        assertThat(PlanTurnGuard.hasSuccessfulTodoList(assistant)).isTrue();
        assertThat(PlanTurnGuard.shouldNudgeForTodoList(
                "plan", "请做计划", assistant, false, 0)).isFalse();
    }

    @Test
    void shouldNotNudgeForSmallTalk() {
        ChatMessage assistant = new ChatMessage();
        assistant.setInfo(new MessageInfo());
        assertThat(PlanTurnGuard.shouldNudgeForTodoList(
                "plan", "你好", assistant, false, 0)).isFalse();
    }

    @Test
    void shouldNudgeForFinalReportWhenTextTooShort() {
        ChatMessage assistant = new ChatMessage();
        assistant.setInfo(new MessageInfo());
        assistant.setParts(new ArrayList<>());
        MessagePart shortText = new MessagePart();
        shortText.setType(MsgPartType.TEXT);
        shortText.setText("只有一段很短的过渡语");
        assistant.getParts().add(shortText);

        assertThat(PlanTurnGuard.shouldNudgeForFinalReport(assistant, 0)).isTrue();
    }

    @Test
    void shouldNotNudgeForFinalReportWhenLongEnough() {
        ChatMessage assistant = new ChatMessage();
        assistant.setInfo(new MessageInfo());
        assistant.setParts(new ArrayList<>());
        MessagePart longText = new MessagePart();
        longText.setType(MsgPartType.TEXT);
        longText.setText("x".repeat(3000));
        assistant.getParts().add(longText);

        assertThat(PlanTurnGuard.shouldNudgeForFinalReport(assistant, 0)).isFalse();
    }

    @Test
    void shouldNotNudgeForFinalReportWhenDisclaimerPresent() {
        ChatMessage assistant = new ChatMessage();
        assistant.setInfo(new MessageInfo());
        assistant.setParts(new ArrayList<>());
        MessagePart text = new MessagePart();
        text.setType(MsgPartType.TEXT);
        text.setText("简短正文\n\n## 免责声明\n仅供研究参考");
        assistant.getParts().add(text);

        assertThat(PlanTurnGuard.shouldNudgeForFinalReport(assistant, 0)).isFalse();
    }
}
