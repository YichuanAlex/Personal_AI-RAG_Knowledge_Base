package com.winning.ihs.agentrt.tools.batch;

import com.winning.ihs.agentrt.core.project.StorageTestSupport;
import com.winning.ihs.agentrt.sess.content.SessionTodo;
import com.winning.ihs.agentrt.tools.base.ContextHolder;
import com.winning.ihs.agentrt.tools.todo.TodoDelTool;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class TodoDelToolTest {

    private static final String SESSION = "test-session-todo-del";

    private final TodoDelTool tool = new TodoDelTool();

    @TempDir
    Path tempDir;

    private AutoCloseable storageScope;

    @BeforeEach
    void setUp() throws Exception {
        storageScope = StorageTestSupport.isolate(tempDir);
        SessionTodo.getTodoStore().clear();
        ContextHolder.setSessionID(SESSION);
        ContextHolder.setAgentName("plan");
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
    void deletesByIdAndKeepsOthers() {
        SessionTodo.Info keep = new SessionTodo.Info("keep");
        keep.setStatus("pending");
        SessionTodo.Info drop = new SessionTodo.Info("drop");
        drop.setStatus("pending");
        SessionTodo.add(SESSION, List.of(keep, drop));

        Map<String, Object> result = tool.todoDel(List.of(drop.getId()));
        assertThat(result).doesNotContainKey("error");
        assertThat(SessionTodo.get(SESSION)).hasSize(1);
        assertThat(SessionTodo.get(SESSION).get(0).getContent()).isEqualTo("keep");
    }

    @Test
    void rejectsDeletingInProgress() {
        SessionTodo.Info running = new SessionTodo.Info("running");
        running.setStatus("in_progress");
        SessionTodo.add(SESSION, List.of(running));

        Map<String, Object> result = tool.todoDel(List.of(running.getId()));
        assertThat(result).containsKey("error");
        assertThat(String.valueOf(result.get("error"))).contains("in_progress");
        assertThat(SessionTodo.get(SESSION)).hasSize(1);
    }

    @Test
    void reportsNotFoundIds() {
        SessionTodo.add(SESSION, List.of(item("only", "pending")));
        Map<String, Object> result = tool.todoDel(List.of("missing-id"));
        assertThat(result).doesNotContainKey("error");
        assertThat(String.valueOf(result.get("output"))).contains("not found");
        assertThat(SessionTodo.get(SESSION)).hasSize(1);
    }

    private static SessionTodo.Info item(String content, String status) {
        SessionTodo.Info info = new SessionTodo.Info();
        info.setContent(content);
        info.setStatus(status);
        return info;
    }
}
