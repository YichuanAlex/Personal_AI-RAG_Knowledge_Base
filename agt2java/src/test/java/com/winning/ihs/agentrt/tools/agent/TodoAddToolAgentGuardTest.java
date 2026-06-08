package com.winning.ihs.agentrt.tools.agent;

import com.winning.ihs.agentrt.sess.content.SessionTodo;
import com.winning.ihs.agentrt.tools.base.ContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class TodoAddToolAgentGuardTest {

    private String sessionId;
    private TodoAddTool tool;

    @BeforeEach
    void setUp() {
        sessionId = "test-session-todo-guard-" + UUID.randomUUID();
        SessionTodo.clearSession(sessionId);
        tool = new TodoAddTool();
        ContextHolder.setSessionID(sessionId);
    }

    @AfterEach
    void tearDown() {
        SessionTodo.clearSession(sessionId);
        ContextHolder.clear();
    }

    @Test
    void buildAgentTodoAddUsesSkillSource() {
        ContextHolder.setAgentName("build");
        Map<String, Object> result = tool.todoAdd(List.of(Map.of("content", "task", "priority", "low")));
        assertThat(result).doesNotContainKey("error");
        assertThat(result).containsKey("output");
        @SuppressWarnings("unchecked")
        List<SessionTodo.Info> todos = (List<SessionTodo.Info>)
                ((Map<String, Object>) result.get("metadata")).get("todos");
        assertThat(todos).hasSize(1);
        assertThat(todos.get(0).getSource()).isEqualTo("skill");
    }

    @Test
    void planAgentMayTodoAdd() {
        ContextHolder.setAgentName("plan");
        Map<String, Object> result = tool.todoAdd(List.of(Map.of("content", "task", "priority", "low")));
        assertThat(result).doesNotContainKey("error");
        assertThat(result).containsKey("output");
    }
}
