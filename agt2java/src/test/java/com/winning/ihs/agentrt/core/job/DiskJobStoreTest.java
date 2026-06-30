package com.winning.ihs.agentrt.core.job;

import com.winning.ihs.agentrt.base.api.DiskJobApiImpl;
import com.winning.ihs.agentrt.base.api.JobApiHolder;
import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.base.model.JobTodo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.project.Storage;
import com.winning.ihs.agentrt.core.project.StorageTestSupport;
import org.junit.jupiter.api.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Disk 模式 Job 存储测试 — 验证 DiskJobStore 和 DiskJobApiImpl 的完整功能。
 *
 * <p>使用 StorageTestSupport.isolate() 确保写入临时目录而非项目目录。</p>
 */
class DiskJobStoreTest {

    private DiskJobStore store;
    private DiskJobApiImpl api;
    private Path tempDir;
    private AutoCloseable isolated;

    @BeforeEach
    void setUp() throws IOException {
        tempDir = Files.createTempDirectory("disk-job-test");
        AgentRTProp.INSTANCE.getStore().setMode("disk");
        isolated = StorageTestSupport.isolate(tempDir);

        store = new DiskJobStore();
        api = new DiskJobApiImpl();
        JobApiHolder.INSTANCE = api;
    }

    @AfterEach
    void tearDown() throws Exception {
        if (isolated != null) isolated.close();
        JobApiHolder.INSTANCE = null;
        DiskJobApiImpl.INSTANCE = null;
        AgentRTProp.INSTANCE.getStore().setMode("db");
        deleteRecursive(tempDir);
    }

    // ==================== JobDef CRUD ====================

    @Nested
    class JobDefCRUD {

        @Test
        void upsertAndGetDefByKey() {
            JobDef def = createJobDef("builtin:global:memory.extract", "builtin", "global", "memory.extract");
            store.upsertDef(def);

            // Verify via scan (listDefsByScope) — uses Storage.list + Storage.read
            List<JobDef> found = store.listDefsByScope("global");
            assertThat(found).hasSize(1);
            assertThat(found.get(0).getJobKey()).isEqualTo("builtin:global:memory.extract");
            assertThat(found.get(0).getName()).isEqualTo("memory.extract");
        }

        @Test
        void upsertOverwritesExisting() {
            JobDef def1 = createJobDef("test:scope:job1", "test", "scope", "job1");
            def1.setHandler("handler_v1");
            store.upsertDef(def1);

            JobDef def2 = createJobDef("test:scope:job1", "test", "scope", "job1");
            def2.setHandler("handler_v2");
            def2.setVersion(2);
            store.upsertDef(def2);

            List<JobDef> found = store.listDefsByScope("scope");
            assertThat(found).hasSize(1);
            assertThat(found.get(0).getHandler()).isEqualTo("handler_v2");
            assertThat(found.get(0).getVersion()).isEqualTo(2);
        }

        @Test
        void listDefsByScope() {
            store.upsertDef(createJobDef("test:scopeA:job1", "test", "scopeA", "job1"));
            store.upsertDef(createJobDef("test:scopeA:job2", "test", "scopeA", "job2"));
            store.upsertDef(createJobDef("test:scopeB:job3", "test", "scopeB", "job3"));

            assertThat(store.listDefsByScope("scopeA")).hasSize(2);
            assertThat(store.listDefsByScope("scopeB")).hasSize(1);
        }

        @Test
        void listDialogJobsByWorkspaceScopeWithColons() {
            JobDef def = createJobDef(
                    "dialog:workspace:default:daily-job",
                    "dialog",
                    "workspace:default",
                    "daily-job");
            store.upsertDef(def);

            assertThat(store.listDefsByScope("workspace:default")).hasSize(1);
            assertThat(store.getDefByKey("dialog:workspace:default:daily-job")).isNotNull();
            assertThat(store.getDefByKey("dialog:workspace:default:daily-job").getScope())
                    .isEqualTo("workspace:default");

            Path encoded = Path.of(Storage.state().dir(), "job", "jobdef", "by-key",
                    DiskJobStore.encodePathSegment("dialog:workspace:default:daily-job") + ".json");
            assertThat(encoded).exists();
        }

        @Test
        void upsertMigratesLegacyColonPathToByKeyLayout() {
            JobDef def = createJobDef(
                    "dialog:workspace:/Users/kami/tmp/linxi_ws:daily-novel-chapter",
                    "dialog",
                    "workspace:/Users/kami/tmp/linxi_ws",
                    "daily-novel-chapter");
            // 模拟旧版直写 scope/jobKey 路径
            Storage.write(new String[]{
                    "jobdef",
                    "workspace:/Users/kami/tmp/linxi_ws",
                    "dialog:workspace:/Users/kami/tmp/linxi_ws:daily-novel-chapter",
            }, def);

            store.upsertDef(def);

            Path canonical = Path.of(Storage.state().dir(), "job", "jobdef", "by-key",
                    DiskJobStore.encodePathSegment(def.getJobKey()) + ".json");
            assertThat(canonical).exists();
            assertThat(store.listDefsAll()).hasSize(1);
        }

        @Test
        void listDefsAll() {
            store.upsertDef(createJobDef("a:b:job1", "a", "b", "job1"));
            store.upsertDef(createJobDef("c:d:job2", "c", "d", "job2"));

            List<JobDef> all = store.listDefsAll();
            assertThat(all).hasSize(2);
        }

        @Test
        void removeDefDeletesJobDefAndPendingTodos() {
            JobDef def = createJobDef("test:scope:job1", "test", "scope", "job1");
            store.upsertDef(def);
            JobTodo todo = createTodo("todo1", "test:scope:job1");
            store.insertTodo(todo);

            boolean removed = store.removeDef("test:scope:job1");
            assertThat(removed).isTrue();
            assertThat(store.listDefsByScope("scope")).isEmpty();
            assertThat(store.listPendingByJobKey("test:scope:job1")).isEmpty();
        }

        @Test
        void enableDefChangesEnabled() {
            JobDef def = createJobDef("test:scope:toggle", "test", "scope", "toggle");
            store.upsertDef(def);

            store.enableDef("test:scope:toggle", false);
            List<JobDef> found = store.listDefsByScope("scope");
            assertThat(found.get(0).getEnabled()).isEqualTo(0);

            store.enableDef("test:scope:toggle", true);
            found = store.listDefsByScope("scope");
            assertThat(found.get(0).getEnabled()).isEqualTo(1);
        }

        @Test
        void updateNextFireChangesNextFireAt() {
            JobDef def = createJobDef("test:scope:fire", "test", "scope", "fire");
            def.setNextFireAt(1000);
            store.upsertDef(def);

            store.updateNextFire("test:scope:fire", 2000);

            List<JobDef> found = store.listDefsByScope("scope");
            assertThat(found.get(0).getNextFireAt()).isEqualTo(2000);
        }

        @Test
        void listDueReturnsEnabledAndDueDefs() {
            long now = System.currentTimeMillis();

            JobDef due = createJobDef("test:scope:due", "test", "scope", "due");
            due.setNextFireAt(now - 1000);
            store.upsertDef(due);

            JobDef notDue = createJobDef("test:scope:notdue", "test", "scope", "notdue");
            notDue.setNextFireAt(now + 60000);
            store.upsertDef(notDue);

            JobDef disabled = createJobDef("test:scope:disabled", "test", "scope", "disabled");
            disabled.setEnabled(0);
            disabled.setNextFireAt(now - 1000);
            store.upsertDef(disabled);

            List<JobDef> dueList = store.listDue(now, 10);
            assertThat(dueList).hasSize(1);
            assertThat(dueList.get(0).getJobKey()).isEqualTo("test:scope:due");
        }

        @Test
        void jobDefWrittenToFileSystem() {
            JobDef def = createJobDef("file:scope:testJob", "file", "scope", "testJob");
            store.upsertDef(def);

            Path filePath = Path.of(Storage.state().dir(), "job", "jobdef", "by-key",
                    DiskJobStore.encodePathSegment("file:scope:testJob") + ".json");
            assertThat(filePath).exists();
        }
    }

    // ==================== JobTodo CRUD ====================

    @Nested
    class JobTodoCRUD {

        @Test
        void insertAndListTodos() {
            JobTodo todo = createTodo("todo_001", "test:scope:job1");
            store.insertTodo(todo);

            List<JobTodo> found = store.listTodosByJobKey("test:scope:job1");
            assertThat(found).hasSize(1);
            assertThat(found.get(0).getId()).isEqualTo("todo_001");
            assertThat(found.get(0).getJobKey()).isEqualTo("test:scope:job1");
            assertThat(found.get(0).getStatus()).isEqualTo("pending");
        }

        @Test
        void todoWrittenUnderJobDirectory() {
            store.insertTodo(createTodo("todo_path", "test:scope:job1"));
            Path filePath = Path.of(Storage.state().dir(), "job", "jobtodo", "todo_path.json");
            assertThat(filePath).exists();
        }

        @Test
        void migratesLegacyTodoFromRootJobtodoDir() {
            JobTodo todo = createTodo("legacy_todo", "test:scope:job1");
            Storage.write(DiskJobStore.legacyTodoKey("legacy_todo"), todo);

            assertThat(store.getTodoById("legacy_todo")).isNotNull();

            Path canonical = Path.of(Storage.state().dir(), "job", "jobtodo", "legacy_todo.json");
            Path legacy = Path.of(Storage.state().dir(), "jobtodo", "legacy_todo.json");
            assertThat(canonical).exists();
            assertThat(legacy).doesNotExist();
        }

        @Test
        void migratesLegacyDefByKeyFromRootJobdefDir() {
            JobDef def = createJobDef("legacy:scope:job", "legacy", "scope", "job");
            Storage.write(DiskJobStore.legacyDefKeyByJobKey(def.getJobKey()), def);

            assertThat(store.getDefByKey(def.getJobKey())).isNotNull();

            Path canonical = Path.of(Storage.state().dir(), "job", "jobdef", "by-key",
                    DiskJobStore.encodePathSegment(def.getJobKey()) + ".json");
            Path legacy = Path.of(Storage.state().dir(), "jobdef", "by-key",
                    DiskJobStore.encodePathSegment(def.getJobKey()) + ".json");
            assertThat(canonical).exists();
            assertThat(legacy).doesNotExist();
        }

        @Test
        void claimTodoChangesStatusToRunning() {
            long now = System.currentTimeMillis();
            JobTodo todo = createTodo("todo_claim1", "test:scope:job1");
            store.insertTodo(todo);

            boolean claimed = store.claimTodo("todo_claim1", "executor1", now, now);
            assertThat(claimed).isTrue();

            List<JobTodo> running = store.listRunningTodos();
            assertThat(running).hasSize(1);
            assertThat(running.get(0).getStatus()).isEqualTo("running");
            assertThat(running.get(0).getExecutorId()).isEqualTo("executor1");
        }

        @Test
        void claimTodoFailsForNonPending() {
            long now = System.currentTimeMillis();
            JobTodo todo = createTodo("todo_claim2", "test:scope:job1");
            todo.setStatus("running");
            store.insertTodo(todo);

            boolean claimed = store.claimTodo("todo_claim2", "executor2", now, now);
            assertThat(claimed).isFalse();
        }

        @Test
        void updateTerminalSetsFinalState() {
            long now = System.currentTimeMillis();
            JobTodo todo = createTodo("todo_term1", "test:scope:job1");
            todo.setStatus("running");
            store.insertTodo(todo);

            store.updateTerminal("todo_term1", "completed", now, 500L, "Success", null);

            List<JobTodo> found = store.listTodosByJobKey("test:scope:job1");
            assertThat(found.get(0).getStatus()).isEqualTo("completed");
            assertThat(found.get(0).getFinishedAt()).isEqualTo(now);
            assertThat(found.get(0).getDurationMs()).isEqualTo(500);
        }

        @Test
        void updateTodoStatusChangesStatusOnly() {
            JobTodo todo = createTodo("todo_status1", "test:scope:job1");
            store.insertTodo(todo);

            store.updateTodoStatus("todo_status1", "killed");

            List<JobTodo> found = store.listTodosByJobKey("test:scope:job1");
            assertThat(found.get(0).getStatus()).isEqualTo("killed");
        }

        @Test
        void deleteTodoRemovesTodo() {
            JobTodo todo = createTodo("todo_del1", "test:scope:job1");
            store.insertTodo(todo);

            boolean deleted = store.deleteTodo("todo_del1");
            assertThat(deleted).isTrue();
            assertThat(store.listTodosByJobKey("test:scope:job1")).isEmpty();
        }
    }

    // ==================== Todo 查询 ====================

    @Nested
    class TodoQueries {

        @Test
        void listRunningTodos() {
            store.insertTodo(createTodo("run1", "job1"));
            store.claimTodo("run1", "executor", System.currentTimeMillis(), System.currentTimeMillis());
            store.insertTodo(createTodo("run2", "job2"));

            List<JobTodo> running = store.listRunningTodos();
            assertThat(running).hasSize(1);
            assertThat(running.get(0).getId()).isEqualTo("run1");
        }

        @Test
        void listPendingByJobKey() {
            store.insertTodo(createTodo("pend1", "test:scope:job1"));
            store.insertTodo(createTodo("pend2", "test:scope:job1"));
            store.insertTodo(createTodo("pend3", "test:scope:job2"));

            assertThat(store.listPendingByJobKey("test:scope:job1")).hasSize(2);
        }

        @Test
        void listTodosByJobKey() {
            store.insertTodo(createTodo("all1", "test:scope:job1"));
            store.insertTodo(createTodo("all2", "test:scope:job1"));
            store.insertTodo(createTodo("all3", "test:scope:job2"));

            assertThat(store.listTodosByJobKey("test:scope:job1")).hasSize(2);
        }

        @Test
        void countActiveByJobKey() {
            store.insertTodo(createTodo("act1", "test:scope:job1"));
            store.insertTodo(createTodo("act2", "test:scope:job1"));
            store.insertTodo(createTodo("act3", "test:scope:job2"));

            assertThat(store.countActiveByJobKey("test:scope:job1")).isEqualTo(2);
        }

        @Test
        void listClaimableReturnsDuePendingTodos() {
            long now = System.currentTimeMillis();

            JobTodo due = createTodo("claim1", "job1");
            due.setFireAt(now - 1000);
            store.insertTodo(due);

            JobTodo notDue = createTodo("claim2", "job2");
            notDue.setFireAt(now + 60000);
            store.insertTodo(notDue);

            List<JobTodo> claimable = store.listClaimable(now, 10);
            assertThat(claimable).hasSize(1);
            assertThat(claimable.get(0).getId()).isEqualTo("claim1");
        }
    }

    // ==================== DiskJobApiImpl 委托测试 ====================

    @Nested
    class DiskJobApiImplTests {

        @Test
        void apiListDefsDelegatesToStore() {
            store.upsertDef(createJobDef("api:scope:job1", "api", "scope", "job1"));
            store.upsertDef(createJobDef("api:scope:job2", "api", "scope", "job2"));

            List<JobDef> defs = api.listDefs("scope");
            assertThat(defs).hasSize(2);
        }

        @Test
        void apiTriggerCreatesPendingTodo() {
            JobDef def = createJobDef("api:scope:trigger", "api", "scope", "trigger");
            store.upsertDef(def);

            String todoId = api.trigger("api:scope:trigger");
            assertThat(todoId).isNotNull();
            assertThat(todoId).startsWith("job_");

            List<JobTodo> todos = store.listTodosByJobKey("api:scope:trigger");
            assertThat(todos).hasSize(1);
            assertThat(todos.get(0).getStatus()).isEqualTo("pending");
            assertThat(todos.get(0).getTriggerMode()).isEqualTo("manual");
        }

        @Test
        void apiTriggerThrowsForUnknownJob() {
            Assertions.assertThrows(IllegalArgumentException.class, () -> {
                api.trigger("nonexistent:key:job");
            });
        }

        @Test
        void apiTriggerThrowsForDisabledJob() {
            JobDef def = createJobDef("api:scope:disabled", "api", "scope", "disabled");
            def.setEnabled(0);
            store.upsertDef(def);

            Assertions.assertThrows(IllegalArgumentException.class, () -> {
                api.trigger("api:scope:disabled");
            });
        }

        @Test
        void apiKillTodoChangesStatusToKilled() {
            JobTodo todo = createTodo("api_kill1", "api:scope:job1");
            todo.setStatus("running");
            store.insertTodo(todo);

            boolean killed = api.killTodo("api_kill1");
            assertThat(killed).isTrue();

            List<JobTodo> todos = api.listAllTodosByJobKey("api:scope:job1");
            assertThat(todos.get(0).getStatus()).isEqualTo("killed");
        }

        @Test
        void apiRegisterDefUpsertsDef() {
            JobDef def = createJobDef("api:scope:register", "api", "scope", "register");
            JobDef result = api.registerDef(def);
            assertThat(result).isNotNull();

            List<JobDef> found = store.listDefsByScope("scope");
            assertThat(found).isNotEmpty();
        }

        @Test
        void apiRemoveDefDeletesDef() {
            JobDef def = createJobDef("api:scope:remove", "api", "scope", "remove");
            store.upsertDef(def);

            boolean removed = api.removeDef("api:scope:remove");
            assertThat(removed).isTrue();
            assertThat(store.listDefsByScope("scope")).isEmpty();
        }

        @Test
        void apiEnableDefChangesEnabled() {
            JobDef def = createJobDef("api:scope:toggle", "api", "scope", "toggle");
            store.upsertDef(def);

            api.enableDef("api:scope:toggle", false);
            assertThat(store.listDefsByScope("scope").get(0).getEnabled()).isEqualTo(0);

            api.enableDef("api:scope:toggle", true);
            assertThat(store.listDefsByScope("scope").get(0).getEnabled()).isEqualTo(1);
        }
    }

    // ==================== 辅助方法 ====================

    private JobDef createJobDef(String jobKey, String source, String scope, String name) {
        JobDef def = new JobDef();
        def.setJobKey(jobKey);
        def.setSource(source);
        def.setScope(scope);
        def.setName(name);
        def.setHandler(name);
        def.setRunMode("BEAN");
        def.setTriggerType("fixed_delay");
        def.setTriggerExpr("fixed_delay:5m");
        def.setRouteStrategy("any");
        def.setMisfireStrategy("IGNORE");
        def.setBlockStrategy("SERIAL");
        def.setTimeoutSec(3600);
        def.setMaxRetries(0);
        def.setRetryIntervalSec(0);
        def.setEnabled(1);
        def.setVersion(1);
        def.setNextFireAt(System.currentTimeMillis());
        def.setCreatedAt(System.currentTimeMillis());
        def.setUpdatedAt(System.currentTimeMillis());
        return def;
    }

    private JobTodo createTodo(String id, String jobKey) {
        JobTodo todo = new JobTodo();
        todo.setId(id);
        todo.setJobKey(jobKey);
        todo.setFireAt(System.currentTimeMillis());
        todo.setStatus("pending");
        todo.setTriggerMode("cron");
        todo.setAttempt(1);
        todo.setShardIndex(0);
        todo.setShardTotal(1);
        todo.setCreatedAt(System.currentTimeMillis());
        return todo;
    }

    private void deleteRecursive(Path dir) throws IOException {
        if (Files.exists(dir)) {
            Files.walk(dir)
                .sorted(java.util.Comparator.reverseOrder())
                .forEach(p -> {
                    try { Files.deleteIfExists(p); } catch (IOException ignored) {}
                });
        }
    }
}
