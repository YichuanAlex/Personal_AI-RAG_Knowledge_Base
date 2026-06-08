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

class TodoDelToolTest {

    private String sessionId;
    private final TodoDelTool tool = new TodoDelTool();

    @BeforeEach
    void setUp() {
        sessionId = "test-session-todo-del-" + UUID.randomUUID();
        SessionTodo.clearSession(sessionId);
        ContextHolder.setSessionID(sessionId);
        ContextHolder.setAgentName("plan");
    }

    @AfterEach
    void tearDown() {
        SessionTodo.clearSession(sessionId);
        ContextHolder.clear();
    }

    @Test
    void deletesByIdAndKeepsOthers() {
        SessionTodo.Info keep = new SessionTodo.Info("keep");
        keep.setStatus("pending");
        SessionTodo.Info drop = new SessionTodo.Info("drop");
        drop.setStatus("pending");
        SessionTodo.add(sessionId, List.of(keep, drop));

        Map<String, Object> result = tool.todoDel(List.of(drop.getId()));
        assertThat(result).doesNotContainKey("error");
        assertThat(SessionTodo.get(sessionId)).hasSize(1);
        assertThat(SessionTodo.get(sessionId).get(0).getContent()).isEqualTo("keep");
    }

    @Test
    void rejectsDeletingInProgress() {
        SessionTodo.Info running = new SessionTodo.Info("running");
        running.setStatus("in_progress");
        SessionTodo.add(sessionId, List.of(running));

        Map<String, Object> result = tool.todoDel(List.of(running.getId()));
        assertThat(result).containsKey("error");
        assertThat(String.valueOf(result.get("error"))).contains("in_progress");
        assertThat(SessionTodo.get(sessionId)).hasSize(1);
    }

    @Test
    void reportsNotFoundIds() {
        SessionTodo.add(sessionId, List.of(item("only", "pending")));
        Map<String, Object> result = tool.todoDel(List.of("missing-id"));
        assertThat(result).doesNotContainKey("error");
        assertThat(String.valueOf(result.get("output"))).contains("not found");
        assertThat(SessionTodo.get(sessionId)).hasSize(1);
    }

    private static SessionTodo.Info item(String content, String status) {
        SessionTodo.Info info = new SessionTodo.Info();
        info.setContent(content);
        info.setStatus(status);
        return info;
    }
}
