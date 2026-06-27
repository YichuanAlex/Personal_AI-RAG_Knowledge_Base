package com.winning.ihs.agentrt.job.standalone;

import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.base.model.JobTodo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.job.DiskJobStore;
import com.winning.ihs.agentrt.core.project.StorageTestSupport;
import com.winning.ihs.agentrt.job.definition.JobDefRecord;
import com.winning.ihs.agentrt.job.schedule.CronNextFireCalculator;
import com.winning.ihs.agentrt.job.schedule.JobNextFireSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class DiskTodoGeneratorTest {

    private Path tempDir;
    private AutoCloseable isolated;
    private DiskJobStore store;
    private DiskTodoGenerator generator;

    @BeforeEach
    void setUp() throws Exception {
        tempDir = Files.createTempDirectory("disk-todo-gen");
        AgentRTProp.INSTANCE.getStore().setMode("disk");
        isolated = StorageTestSupport.isolate(tempDir);
        store = new DiskJobStore();
        generator = new DiskTodoGenerator(() -> store, new CronNextFireCalculator());
    }

    @AfterEach
    void tearDown() throws Exception {
        if (isolated != null) isolated.close();
        AgentRTProp.INSTANCE.getStore().setMode("db");
    }

    @Test
    void createsPendingTodoForDueDialogJob() {
        long now = System.currentTimeMillis();
        JobDef def = dialogJob("daily-novel", "0 0 8 * * ?");
        def.setNextFireAt(now - 1000);
        store.upsertDef(def);

        int created = generator.generateDueTodos(5000);

        assertThat(created).isEqualTo(1);
        assertThat(store.listPendingByJobKey(def.getJobKey())).hasSize(1);
        assertThat(store.getDefByKey(def.getJobKey()).getNextFireAt()).isGreaterThan(now);
    }

    @Test
    void onceJobCreatesSingleTodoAndConsumesSchedule() {
        long fireAt = System.currentTimeMillis() - 1000;
        JobDef def = onceDialogJob("weather-once");
        def.setNextFireAt(fireAt);
        store.upsertDef(def);

        int first = generator.generateDueTodos(5000);
        assertThat(first).isEqualTo(1);
        assertThat(store.listPendingByJobKey(def.getJobKey())).hasSize(1);
        assertThat(store.getDefByKey(def.getJobKey()).getNextFireAt()).isEqualTo(JobNextFireSupport.ONCE_CONSUMED);

        // 模拟 Todo 执行完毕被删除后，不应再次生成
        for (JobTodo todo : store.listPendingByJobKey(def.getJobKey())) {
            store.deleteTodo(todo.getId());
        }
        int second = generator.generateDueTodos(5000);
        assertThat(second).isZero();
        assertThat(store.listPendingByJobKey(def.getJobKey())).isEmpty();
    }

    @Test
    void doesNotCreateTodoWhenNextFireIsFarAway() {
        JobDef def = dialogJob("future-job", "0 0 8 * * ?");
        def.setNextFireAt(JobNextFireSupport.initialNextFire(def, System.currentTimeMillis()));
        store.upsertDef(def);

        int created = generator.generateDueTodos(5000);

        assertThat(created).isZero();
        assertThat(store.listPendingByJobKey(def.getJobKey())).isEmpty();
    }

    private static JobDef onceDialogJob(String name) {
        JobDef def = dialogJob(name, "");
        def.setTriggerType("once");
        def.setTriggerExpr("");
        return def;
    }

    private static JobDef dialogJob(String name, String cron) {
        JobDef def = new JobDef();
        String scope = "workspace:/tmp/test-ws";
        def.setJobKey("dialog:" + scope + ":" + name);
        def.setSource("dialog");
        def.setScope(scope);
        def.setName(name);
        def.setHandler("prompt.run");
        def.setRunMode("GLUE_PROMPT");
        def.setTriggerType("cron");
        def.setTriggerExpr(cron);
        def.setTriggerTz("Asia/Shanghai");
        def.setRouteStrategy("any");
        def.setMisfireStrategy(JobDefRecord.MISFIRE_IGNORE);
        def.setBlockStrategy(JobDefRecord.BLOCK_SERIAL);
        def.setEnabled(1);
        return def;
    }
}
