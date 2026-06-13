package com.winning.ihs.agentrt.sess.content;

import com.winning.ihs.agentrt.core.project.StorageTestSupport;
import com.winning.ihs.agentrt.tools.agent.TodoAddTool;
import com.winning.ihs.agentrt.tools.base.ContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class SessionTodoAddTest {

    private static final String SESSION = "test-session-todo-add";

    @TempDir
    Path tempDir;

    private AutoCloseable storageScope;

    @BeforeEach
    void setUp() throws Exception {
        storageScope = StorageTestSupport.isolate(tempDir);
        SessionTodo.getTodoStore().clear();
    }

    @AfterEach
    void tearDown() throws Exception {
        SessionTodo.getTodoStore().clear();
        ContextHolder.clear();
        if (storageScope != null) {
            storageScope.close();
        }
    }

    @Nested
    class SessionTodoAddUnitTests {

        @Test
        void appendPreservesExisting() {
            SessionTodo.add(SESSION, List.of(item("first", "pending", "high")));
            List<SessionTodo.Info> all = SessionTodo.add(SESSION, List.of(item("second", "pending", "low")));

            assertThat(all).hasSize(2);
            assertThat(all).extracting(SessionTodo.Info::getContent)
                    .containsExactly("first", "second");
            assertThat(all.get(0).getId()).isNotBlank();
            assertThat(all.get(1).getId()).isNotBlank();
            assertThat(all.get(0).getId()).isNotEqualTo(all.get(1).getId());
        }

        @Test
        void batchAppendInOneCall() {
            SessionTodo.add(SESSION, List.of(item("one", "pending", "high")));
            List<SessionTodo.Info> all = SessionTodo.add(SESSION, List.of(
                    item("two", "pending", "medium"),
                    item("three", "pending", "low")));
            assertThat(all).hasSize(3);
        }
    }

    @Nested
    class TodoAddToolIntegrationTests {

        private final TodoAddTool tool = new TodoAddTool();

        @BeforeEach
        void bindContext() {
            ContextHolder.setSessionID(SESSION);
            ContextHolder.setAgentName("plan");
        }

        @Test
        void secondCallDoesNotWipeFirst() {
            tool.todoAdd(List.of(Map.of("content", "first", "priority", "high")));
            tool.todoAdd(List.of(Map.of("content", "second", "priority", "low")));

            assertThat(SessionTodo.get(SESSION)).hasSize(2);
        }
    }

    private static SessionTodo.Info item(String content, String status, String priority) {
        SessionTodo.Info info = new SessionTodo.Info();
        info.setContent(content);
        info.setStatus(status);
        info.setPriority(priority);
        return info;
    }
}
