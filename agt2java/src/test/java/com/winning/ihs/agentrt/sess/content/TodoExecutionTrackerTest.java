package com.winning.ihs.agentrt.sess.content;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.part.ToolState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class TodoExecutionTrackerTest {

    @AfterEach
    void tearDown() {
        SessionTodo.getTodoStore().clear();
    }

    @Test
    void onBatchExecuteStartMarksFirstPendingInProgress() {
        SessionTodo.update("session-1", List.of(
                todo("Step 1", "pending"),
                todo("Step 2", "pending")
        ));

        TodoExecutionTracker.onBatchExecuteStart("session-1");

        List<SessionTodo.Info> result = SessionTodo.get("session-1");
        assertThat(result.get(0).getStatus()).isEqualTo("in_progress");
        assertThat(result.get(1).getStatus()).isEqualTo("pending");
    }

    @Test
    void onAssistantToolIterationAdvancesWhenWorkToolCompleted() {
        SessionTodo.setExecutingTodos("session-2", true);
        SessionTodo.update("session-2", List.of(
                todo("Step 1", "in_progress"),
                todo("Step 2", "pending")
        ));

        TodoExecutionTracker.onAssistantToolIteration("session-2", assistantWithCompletedTool("write"));

        List<SessionTodo.Info> result = SessionTodo.get("session-2");
        assertThat(result.get(0).getStatus()).isEqualTo("completed");
        assertThat(result.get(1).getStatus()).isEqualTo("in_progress");
    }

    @Test
    void onAssistantToolIterationSkipsWhenTodoListSucceeded() {
        SessionTodo.setExecutingTodos("session-3", true);
        SessionTodo.update("session-3", List.of(
                todo("Step 1", "in_progress"),
                todo("Step 2", "pending")
        ));

        TodoExecutionTracker.onAssistantToolIteration("session-3", assistantWithCompletedTool("todo_add"));

        List<SessionTodo.Info> result = SessionTodo.get("session-3");
        assertThat(result.get(0).getStatus()).isEqualTo("in_progress");
        assertThat(result.get(1).getStatus()).isEqualTo("pending");
    }

    @Test
    void finalizeOnSessionIdleCompletesRemainingTodos() {
        SessionTodo.setExecutingTodos("session-4", true);
        SessionTodo.update("session-4", List.of(
                todo("Step 1", "completed"),
                todo("Step 2", "in_progress"),
                todo("Step 3", "pending")
        ));

        TodoExecutionTracker.finalizeOnSessionIdle("session-4");

        List<SessionTodo.Info> result = SessionTodo.get("session-4");
        assertThat(result.get(0).getStatus()).isEqualTo("completed");
        assertThat(result.get(1).getStatus()).isEqualTo("completed");
        assertThat(result.get(2).getStatus()).isEqualTo("completed");
    }

    private static SessionTodo.Info todo(String content, String status) {
        SessionTodo.Info info = new SessionTodo.Info(content);
        info.setStatus(status);
        return info;
    }

    private static ChatMessage assistantWithCompletedTool(String toolName) {
        ChatMessage assistant = new ChatMessage();
        assistant.setInfo(new MessageInfo());
        assistant.setParts(new ArrayList<>());
        MessagePart part = MessagePart.toolPartPending(
                "part_1", "ses_1", "msg_1", "call_1", toolName);
        ToolState completed = ToolState.completed(
                part.getState().getInput(),
                "ok",
                "done",
                Map.of(),
                part.getState().getStartTime());
        part.setState(completed);
        assistant.getParts().add(part);
        return assistant;
    }
}
