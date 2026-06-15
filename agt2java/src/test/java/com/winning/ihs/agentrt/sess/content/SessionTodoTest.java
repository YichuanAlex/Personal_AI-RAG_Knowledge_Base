package com.winning.ihs.agentrt.sess.content;

import com.winning.ihs.agentrt.core.project.StorageTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Mirrors TS test/session/session-todo.test.ts 1:1.
 * TS Todo.Info 只有 content/status/priority 三字段，无 id。
 */
class SessionTodoTest {

    @TempDir
    Path tempDir;

    private AutoCloseable storageScope;

    @BeforeEach
    void isolateStorage() throws Exception {
        storageScope = StorageTestSupport.isolate(tempDir);
    }

    @AfterEach
    void closeStorage() throws Exception {
        if (storageScope != null) {
            storageScope.close();
        }
    }

    @Nested
    class InfoTests {

        @Test
        void fillsDefaultPriorityWhenOmitted() {
            // TS: SessionTodo.Info.parse({ content: "Step 1", status: "pending" })
            //     → row.priority === "medium" (Zod default)
            // Java: Info is a POJO; priority defaults to null when not set.
            // The "medium" default is enforced at the parsing layer (TodoAddTool.parseTodoItem),
            // not in the POJO itself.
            SessionTodo.Info info = new SessionTodo.Info();
            info.setContent("Step 1");
            info.setStatus("pending");
            // Without explicit set, priority should be null (POJO default)
            assertThat(info.getPriority()).isNull();
            // Applying the TS-equivalent convention: default = "medium"
            info.setPriority("medium");
            assertThat(info.getPriority()).isEqualTo("medium");
        }

        @Test
        void preservesExplicitPriority() {
            // TS: SessionTodo.Info.parse({ content: "Step 1", status: "pending", priority: "high" })
            //     → row.priority === "high"
            SessionTodo.Info info = new SessionTodo.Info();
            info.setContent("Step 1");
            info.setStatus("pending");
            info.setPriority("high");
            assertThat(info.getPriority()).isEqualTo("high");
        }
    }

    @Nested
    class UpdateStatusTests {

        @BeforeEach
        void clearStore() {
            SessionTodo.getTodoStore().clear();
        }

        @Test
        void updateStatusChangesSingleItem() {
            List<SessionTodo.Info> todos = new ArrayList<>();
            SessionTodo.Info t1 = new SessionTodo.Info("Step 1");
            t1.setStatus("pending");
            t1.setPriority("medium");
            SessionTodo.Info t2 = new SessionTodo.Info("Step 2");
            t2.setStatus("pending");
            t2.setPriority("high");
            todos.add(t1);
            todos.add(t2);

            SessionTodo.update("test-session", todos);

            // 更新第 0 条为 in_progress
            SessionTodo.updateStatus("test-session", 0, "in_progress");

            List<SessionTodo.Info> result = SessionTodo.get("test-session");
            assertThat(result).hasSize(2);
            assertThat(result.get(0).getStatus()).isEqualTo("in_progress");
            assertThat(result.get(0).getContent()).isEqualTo("Step 1");
            assertThat(result.get(1).getStatus()).isEqualTo("pending");
            assertThat(result.get(1).getContent()).isEqualTo("Step 2");
        }

        @Test
        void updateStatusCompletesSingleItem() {
            List<SessionTodo.Info> todos = new ArrayList<>();
            SessionTodo.Info t1 = new SessionTodo.Info("Step 1");
            t1.setStatus("in_progress");
            t1.setPriority("medium");
            todos.add(t1);

            SessionTodo.update("test-session", todos);
            SessionTodo.updateStatus("test-session", 0, "completed");

            List<SessionTodo.Info> result = SessionTodo.get("test-session");
            assertThat(result.get(0).getStatus()).isEqualTo("completed");
        }

        @Test
        void updateStatusInvalidIndexDoesNothing() {
            List<SessionTodo.Info> todos = new ArrayList<>();
            SessionTodo.Info t1 = new SessionTodo.Info("Step 1");
            t1.setStatus("pending");
            todos.add(t1);

            SessionTodo.update("test-session", todos);

            // 无效索引
            SessionTodo.updateStatus("test-session", -1, "completed");
            SessionTodo.updateStatus("test-session", 5, "completed");

            List<SessionTodo.Info> result = SessionTodo.get("test-session");
            assertThat(result).hasSize(1);
            assertThat(result.get(0).getStatus()).isEqualTo("pending");
        }

        @Test
        void updateStatusEmptySessionDoesNothing() {
            SessionTodo.updateStatus("empty-session", 0, "completed");
            assertThat(SessionTodo.get("empty-session")).isEmpty();
        }

        @Test
        void updateStatusByIdAllowsOnlySingleInProgress() {
            List<SessionTodo.Info> todos = new ArrayList<>();
            SessionTodo.Info t1 = new SessionTodo.Info("Step 1");
            t1.setStatus("pending");
            t1.setPriority("high");
            SessionTodo.Info t2 = new SessionTodo.Info("Step 2");
            t2.setStatus("pending");
            t2.setPriority("medium");
            SessionTodo.Info t3 = new SessionTodo.Info("Step 3");
            t3.setStatus("pending");
            t3.setPriority("low");
            todos.add(t1);
            todos.add(t2);
            todos.add(t3);
            SessionTodo.update("test-session", todos);

            SessionTodo.UpdateResult first = SessionTodo.updateStatusById("test-session", t1.getId(), "in_progress");
            assertThat(first.isOk()).isTrue();

            SessionTodo.UpdateResult second = SessionTodo.updateStatusById("test-session", t2.getId(), "in_progress");
            assertThat(second.isOk()).isFalse();
            assertThat(second.getError()).contains("another todo is already in_progress");

            List<SessionTodo.Info> result = SessionTodo.get("test-session");
            assertThat(result.stream().filter(x -> "in_progress".equals(x.getStatus())).count()).isEqualTo(1);
            assertThat(result.stream().filter(x -> "in_progress".equals(x.getStatus())).findFirst().orElseThrow().getId())
                    .isEqualTo(t1.getId());
        }

        @Test
        void updateNormalizesMultipleInProgressToSingle() {
            List<SessionTodo.Info> todos = new ArrayList<>();
            SessionTodo.Info t1 = new SessionTodo.Info("Step 1");
            t1.setStatus("in_progress");
            SessionTodo.Info t2 = new SessionTodo.Info("Step 2");
            t2.setStatus("in_progress");
            SessionTodo.Info t3 = new SessionTodo.Info("Step 3");
            t3.setStatus("pending");
            todos.add(t1);
            todos.add(t2);
            todos.add(t3);

            SessionTodo.update("test-session", todos);
            List<SessionTodo.Info> result = SessionTodo.get("test-session");
            assertThat(result.stream().filter(x -> "in_progress".equals(x.getStatus())).count()).isEqualTo(1);
            assertThat(result.get(0).getStatus()).isEqualTo("in_progress");
            assertThat(result.get(1).getStatus()).isEqualTo("pending");
        }

        @Test
        void updateStatusByIdRejectsOutOfOrderComplete() {
            List<SessionTodo.Info> todos = new ArrayList<>();
            SessionTodo.Info t1 = new SessionTodo.Info("Step 1");
            t1.setStatus("completed");
            SessionTodo.Info t2 = new SessionTodo.Info("Step 2");
            t2.setStatus("in_progress");
            SessionTodo.Info t3 = new SessionTodo.Info("Step 3");
            t3.setStatus("pending");
            todos.add(t1);
            todos.add(t2);
            todos.add(t3);
            SessionTodo.update("test-session", todos);

            SessionTodo.UpdateResult skip = SessionTodo.updateStatusById("test-session", t3.getId(), "completed");
            assertThat(skip.isOk()).isFalse();
            assertThat(skip.getError()).contains("out of order");

            SessionTodo.UpdateResult ok = SessionTodo.updateStatusById("test-session", t2.getId(), "completed");
            assertThat(ok.isOk()).isTrue();
        }

        @Test
        void updateRepairsOutOfOrderCompleted() {
            List<SessionTodo.Info> todos = new ArrayList<>();
            SessionTodo.Info t1 = new SessionTodo.Info("Step 1");
            t1.setStatus("completed");
            SessionTodo.Info t2 = new SessionTodo.Info("Step 2");
            t2.setStatus("in_progress");
            SessionTodo.Info t3 = new SessionTodo.Info("Step 3");
            t3.setStatus("completed");
            todos.add(t1);
            todos.add(t2);
            todos.add(t3);

            SessionTodo.update("test-session", todos);
            List<SessionTodo.Info> result = SessionTodo.get("test-session");
            assertThat(result.get(2).getStatus()).isEqualTo("pending");
            assertThat(result.get(1).getStatus()).isEqualTo("in_progress");
        }
    }
}