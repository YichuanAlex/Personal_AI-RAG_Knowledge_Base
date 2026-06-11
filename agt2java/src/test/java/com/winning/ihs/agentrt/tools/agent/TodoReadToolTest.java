package com.winning.ihs.agentrt.tools.agent;

import com.winning.ihs.agentrt.sess.content.SessionTodo;
import com.winning.ihs.agentrt.tools.base.ContextHolder;
import com.winning.ihs.agentrt.tools.agent.TodoGetTool;
import org.junit.jupiter.api.*;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * TodoGetTool 单元测试 — 验证 TS TodoGetTool 行为 1:1 对齐。
 */
class TodoGetToolTest {

    private TodoGetTool tool;

    @BeforeEach
    void setUp() {
        tool = new TodoGetTool();
    }

    @AfterEach
    void tearDown() {
        SessionTodo.getTodoStore().clear();
        ContextHolder.clear();
    }

    @Test
    void readEmptySessionReturnsEmptyList() {
        ContextHolder.setSessionID("nonexistent-session");
        Map<String, Object> result = tool.todoGet();
        assertThat(result).containsEntry("title", "0 todos");
        @SuppressWarnings("unchecked")
        List<SessionTodo.Info> todos = (List<SessionTodo.Info>) ((Map<String, Object>) result.get("metadata")).get("todos");
        assertThat(todos).isEmpty();
    }

    @Test
    void noSessionContextReturnsError() {
        // 不清除 ContextHolder 时不设定，getSessionID 返回 null
        Map<String, Object> result = tool.todoGet();
        assertThat(result).containsKey("error");
    }

    @Test
    void titleReflectsPendingCount() {
        SessionTodo.update("session-1", List.of(
                createTodo("Task A", "pending"),
                createTodo("Task B", "completed"),
                createTodo("Task C", "in_progress")
        ));
        ContextHolder.setSessionID("session-1");
        Map<String, Object> result = tool.todoGet();
        // TS 基线: status != "completed" 即计数，所以 pending + in_progress = 2
        assertThat(result).containsEntry("title", "2 todos");
    }

    @Test
    void outputIsPrettyPrintedJson() {
        SessionTodo.update("session-pp", List.of(
                createTodo("Pretty Print Test", "pending")
        ));
        ContextHolder.setSessionID("session-pp");
        Map<String, Object> result = tool.todoGet();
        String output = (String) result.get("output");
        // pretty print JSON 含换行和缩进
        assertThat(output).contains("\n");
        assertThat(output).contains("\"content\"");
    }

    private static SessionTodo.Info createTodo(String content, String status) {
        SessionTodo.Info info = new SessionTodo.Info();
        info.setContent(content);
        info.setStatus(status);
        info.setPriority("medium");
        return info;
    }
}