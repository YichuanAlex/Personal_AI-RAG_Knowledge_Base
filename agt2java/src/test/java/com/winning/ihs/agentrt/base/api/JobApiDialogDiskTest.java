package com.winning.ihs.agentrt.base.api;

import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.job.DiskJobStore;
import com.winning.ihs.agentrt.core.project.StorageTestSupport;
import org.junit.jupiter.api.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class JobApiDialogDiskTest {

    private Path tempDir;
    private AutoCloseable isolated;
    private DiskJobStore store;
    private DiskJobApiImpl api;

    @BeforeEach
    void setUp() throws IOException {
        tempDir = Files.createTempDirectory("dialog-job-api-test");
        AgentRTProp.INSTANCE.getStore().setMode("disk");
        isolated = StorageTestSupport.isolate(tempDir);
        store = new DiskJobStore();
        api = new DiskJobApiImpl();
    }

    @AfterEach
    void tearDown() throws Exception {
        if (isolated != null) isolated.close();
        DiskJobApiImpl.INSTANCE = null;
        AgentRTProp.INSTANCE.getStore().setMode("db");
        deleteRecursive(tempDir);
    }

    @Test
    void listDialogDefsFiltersDialogInVisibleScopes() {
        JobDef wsJob = dialogDef("dialog:workspace:/tmp/ws:job-a", "workspace:/tmp/ws", "job-a");
        JobDef otherScope = dialogDef("dialog:workspace:/other:job-c", "workspace:/other", "job-c");
        JobDef builtin = dialogDef("builtin:global:memory", "global", "memory");
        builtin.setSource("builtin");

        store.upsertDef(wsJob);
        store.upsertDef(otherScope);
        store.upsertDef(builtin);

        List<JobDef> result = api.listDialogDefs("/tmp/ws");

        assertThat(result).extracting(JobDef::getJobKey)
                .containsExactly("dialog:workspace:/tmp/ws:job-a");
    }

    @Test
    void upsertDialogScheduleCreatesDialogJob() {
        DialogJobSpec spec = new DialogJobSpec();
        spec.setName("daily-report");
        spec.setDisplayName("日报");
        spec.setAgent("coordinator");
        spec.setPrompt("生成日报");
        spec.setWorkspaceDirectory(tempDir.toString());
        spec.setScheduleMode(DialogJobSpec.ScheduleMode.CRON);
        spec.setCronExpr("0 0 8 * * ?");
        spec.setEnabled(true);
        spec.setOrigin("ui");

        JobDef def = api.upsertDialogSchedule(spec);

        assertThat(def.getSource()).isEqualTo("dialog");
        assertThat(def.getJobKey()).startsWith("dialog:workspace:");
        assertThat(def.getJobKey()).endsWith(":daily-report");
        assertThat(store.getDefByKey(def.getJobKey())).isNotNull();
    }

    private static JobDef dialogDef(String jobKey, String scope, String name) {
        long now = System.currentTimeMillis();
        JobDef def = new JobDef();
        def.setJobKey(jobKey);
        def.setSource("dialog");
        def.setScope(scope);
        def.setName(name);
        def.setDisplayName(name);
        def.setHandler("prompt.run");
        def.setRunMode("GLUE_PROMPT");
        def.setTriggerType("cron");
        def.setTriggerExpr("0 0 8 * * ?");
        def.setTriggerTz("Asia/Shanghai");
        def.setEnabled(1);
        def.setNextFireAt(now + 86_400_000L);
        def.setCreatedAt(now);
        def.setUpdatedAt(now);
        def.setVersion(1);
        return def;
    }

    private static void deleteRecursive(Path path) throws IOException {
        if (path == null || !Files.exists(path)) return;
        try (var walk = Files.walk(path)) {
            walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                }
            });
        }
    }
}
