package com.winning.ihs.agentrt.sess.content;

import com.winning.ihs.agentrt.core.project.StorageTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import com.winning.ihs.agentrt.core.shedule.TodoCleanupScheduler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SessionTodoDeletionTest {

    private static final String SESSION_ID = "deletion-test-session";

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
        TodoCleanupScheduler.INSTANCE.cancelAllForTest();
        SessionTodo.getTodoStore().clear();
        if (storageScope != null) {
            storageScope.close();
        }
    }

    @Test
    void singleCompletedTodoRemainsVisibleWithinDelayWindow() {
        List<SessionTodo.Info> todos = new ArrayList<>();
        SessionTodo.Info item = new SessionTodo.Info("Finish report");
        item.setStatus("in_progress");
        item.setPriority("medium");
        todos.add(item);
        SessionTodo.update(SESSION_ID, todos);

        SessionTodo.updateStatus(SESSION_ID, 0, "completed");
        TodoCleanupScheduler.INSTANCE.cancelSession(SESSION_ID);

        List<SessionTodo.Info> result = SessionTodo.get(SESSION_ID);
        assertThat(result).hasSize(1);
        assertThat(result.get(0).getStatus()).isEqualTo("completed");
        assertThat(result.get(0).getUpdatedAt()).isNotNull();
    }

    @Test
    void getPurgesSessionWhenAllCompletedAndDelayExpired() {
        List<SessionTodo.Info> todos = new ArrayList<>();
        SessionTodo.Info item = new SessionTodo.Info("Only one");
        item.setStatus("pending");
        todos.add(item);
        SessionTodo.update(SESSION_ID, todos);

        SessionTodo.updateStatus(SESSION_ID, 0, "completed");
        TodoCleanupScheduler.INSTANCE.cancelSession(SESSION_ID);

        long expiredAt = System.currentTimeMillis() - TodoCleanupScheduler.COMPLETED_DELETE_DELAY_MS - 1_000L;
        SessionTodo.get(SESSION_ID).get(0).setUpdatedAt(expiredAt);

        assertThat(SessionTodo.get(SESSION_ID)).isEmpty();
    }

    @Test
    void partialCompletedDoesNotDeleteAnyTodo() {
        List<SessionTodo.Info> todos = new ArrayList<>();
        SessionTodo.Info t1 = new SessionTodo.Info("Done A");
        t1.setStatus("completed");
        t1.setUpdatedAt(System.currentTimeMillis());
        SessionTodo.Info t2 = new SessionTodo.Info("Done B");
        t2.setStatus("completed");
        t2.setUpdatedAt(System.currentTimeMillis());
        SessionTodo.Info t3 = new SessionTodo.Info("Still pending");
        t3.setStatus("pending");
        todos.add(t1);
        todos.add(t2);
        todos.add(t3);
        SessionTodo.update(SESSION_ID, todos);

        assertThat(SessionTodo.get(SESSION_ID)).hasSize(3);
        assertThat(SessionTodo.get(SESSION_ID).stream().filter(t -> "completed".equals(t.getStatus())).count())
                .isEqualTo(2);
    }

    @Test
    void allCompletedRemainUntilDelayExpiresThenGetIsEmpty() {
        List<SessionTodo.Info> todos = new ArrayList<>();
        for (String label : List.of("A", "B", "C")) {
            SessionTodo.Info item = new SessionTodo.Info(label);
            item.setStatus("pending");
            todos.add(item);
        }
        SessionTodo.update(SESSION_ID, todos);

        for (int i = 0; i < 3; i++) {
            SessionTodo.updateStatus(SESSION_ID, i, "completed");
        }
        TodoCleanupScheduler.INSTANCE.cancelSession(SESSION_ID);

        assertThat(SessionTodo.get(SESSION_ID)).hasSize(3);
        assertThat(SessionTodo.isAllCompleted(SessionTodo.get(SESSION_ID))).isTrue();

        long expiredAt = System.currentTimeMillis() - TodoCleanupScheduler.COMPLETED_DELETE_DELAY_MS - 1_000L;
        for (SessionTodo.Info info : SessionTodo.getTodoStore().get(SESSION_ID)) {
            info.setUpdatedAt(expiredAt);
        }

        assertThat(SessionTodo.get(SESSION_ID)).isEmpty();
    }

    @Test
    void removeAllForSessionClearsTodosAndPublishesEmptyList() {
        List<SessionTodo.Info> todos = new ArrayList<>();
        SessionTodo.Info item = new SessionTodo.Info("Gone");
        item.setStatus("completed");
        item.setUpdatedAt(System.currentTimeMillis());
        todos.add(item);
        SessionTodo.update(SESSION_ID, todos);

        SessionTodo.removeAllForSession(SESSION_ID);

        assertThat(SessionTodo.get(SESSION_ID)).isEmpty();
        assertThat(SessionTodo.getTodoStore().get(SESSION_ID)).isEmpty();
    }

    @Test
    void removeByIdPhysicallyRemovesSingleTodo() {
        List<SessionTodo.Info> todos = new ArrayList<>();
        SessionTodo.Info item = new SessionTodo.Info("Remove me");
        item.setStatus("completed");
        item.setUpdatedAt(System.currentTimeMillis());
        todos.add(item);
        SessionTodo.update(SESSION_ID, todos);

        String todoId = item.getId();
        SessionTodo.removeById(SESSION_ID, todoId);

        assertThat(SessionTodo.get(SESSION_ID)).isEmpty();
    }

    @Test
    void inProgressDoesNotTriggerSessionDeletionScheduling() {
        List<SessionTodo.Info> todos = new ArrayList<>();
        SessionTodo.Info item = new SessionTodo.Info("Keep pending");
        item.setStatus("pending");
        todos.add(item);
        SessionTodo.update(SESSION_ID, todos);

        SessionTodo.updateStatus(SESSION_ID, 0, "in_progress");

        assertThat(SessionTodo.get(SESSION_ID)).hasSize(1);
        assertThat(SessionTodo.get(SESSION_ID).get(0).getStatus()).isEqualTo("in_progress");
    }
}
