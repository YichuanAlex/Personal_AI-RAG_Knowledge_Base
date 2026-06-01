package com.winning.ihs.agentrt.tools.agent;

import com.winning.ihs.agentrt.tools.base.ContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class TodoAddToolAgentGuardTest {

    private TodoAddTool tool;

    @BeforeEach
    void setUp() {
        tool = new TodoAddTool();
        ContextHolder.setSessionID("test-session-todo-guard");
    }

    @AfterEach
    void tearDown() {
        ContextHolder.clear();
    }

    @Test
    void buildAgentMustUsePlanEnterFirst() {
        ContextHolder.setAgentName("build");
        Map<String, Object> result = tool.todoAdd(List.of(Map.of("content", "task", "priority", "low")));
        assertThat(result).containsKey("error");
        assertThat(String.valueOf(result.get("error"))).contains("plan_enter");
    }

    @Test
    void planAgentMayTodoAdd() {
        ContextHolder.setAgentName("plan");
        Map<String, Object> result = tool.todoAdd(List.of(Map.of("content", "task", "priority", "low")));
        assertThat(result).doesNotContainKey("error");
        assertThat(result).containsKey("output");
    }
}
