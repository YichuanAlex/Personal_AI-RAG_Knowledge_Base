package com.winning.ihs.agentrt.tools.agent;

import com.winning.ihs.agentrt.core.project.StorageTestSupport;
import com.winning.ihs.agentrt.sess.content.SessionTodo;
import com.winning.ihs.agentrt.tools.base.ContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class TodoAddToolAgentGuardTest {

    private TodoAddTool tool;

    @TempDir
    Path tempDir;

    private AutoCloseable storageScope;

    @BeforeEach
    void setUp() throws Exception {
        storageScope = StorageTestSupport.isolate(tempDir);
        SessionTodo.getTodoStore().clear();
        tool = new TodoAddTool();
        ContextHolder.setSessionID("test-session-todo-guard");
    }

    @AfterEach
    void tearDown() throws Exception {
        SessionTodo.getTodoStore().clear();
        ContextHolder.clear();
        if (storageScope != null) {
            storageScope.close();
        }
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
