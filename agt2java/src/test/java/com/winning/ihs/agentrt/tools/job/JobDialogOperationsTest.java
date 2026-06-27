package com.winning.ihs.agentrt.tools.job;

import com.winning.ihs.agentrt.base.api.DialogJobSpec;
import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.base.model.JobTodo;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class JobDialogOperationsTest {

    @Test
    void buildDialogDefUsesAgentWorkspaceRootScope() {
        DialogJobSpec spec = new DialogJobSpec();
        spec.setName("daily-novel");
        spec.setDisplayName("每日小说");
        spec.setAgent("build");
        spec.setPrompt("写下一章");
        spec.setWorkspaceDirectory("/Users/kami/tmp/linxi_ws");
        spec.setScheduleMode(DialogJobSpec.ScheduleMode.CRON);
        spec.setCronExpr("0 40 17 * * ?");
        spec.setEnabled(true);

        JobDef def = JobDialogOperations.buildDialogDef(spec, agent -> {
            if ("build".equals(agent)) {
                return "workspace:/Users/kami/tmp/linxi_ws";
            }
            return "workspace:" + spec.getWorkspaceDirectory();
        });

        assertThat(def.getSource()).isEqualTo("dialog");
        assertThat(def.getHandler()).isEqualTo("prompt.run");
        assertThat(def.getScope()).isEqualTo("workspace:/Users/kami/tmp/linxi_ws");
        assertThat(def.getJobKey()).isEqualTo("dialog:workspace:/Users/kami/tmp/linxi_ws:daily-novel");
        assertThat(def.getTriggerExpr()).isEqualTo("0 40 17 * * ?");
        assertThat(def.getNextFireAt()).isGreaterThan(System.currentTimeMillis() - 60_000);
    }

    @Test
    void buildDialogDefStoresOnceAtMsForOnceSchedule() {
        long fireAt = System.currentTimeMillis() + 7200_000;
        DialogJobSpec spec = new DialogJobSpec();
        spec.setName("weather-once");
        spec.setPrompt("写天气");
        spec.setWorkspaceDirectory("/tmp/ws");
        spec.setScheduleMode(DialogJobSpec.ScheduleMode.ONCE);
        spec.setOnceAtMs(fireAt);
        spec.setEnabled(true);

        JobDef def = JobDialogOperations.buildDialogDef(spec, agent -> "workspace:/tmp/ws");

        assertThat(def.getTriggerType()).isEqualTo("once");
        assertThat(def.getNextFireAt()).isEqualTo(fireAt);
        assertThat(def.getParamsJson()).contains("\"_onceAtMs\":" + fireAt);
    }

    @Test
    void beginExecutionPersistsRunningHistory() {
        JobDef def = new JobDef();
        def.setParamsJson("{\"agent\":\"build\",\"prompt\":\"x\"}");
        JobTodo todo = new JobTodo();
        todo.setId("job_run1");
        todo.setTriggerMode("manual");
        todo.setFireAt(1000L);
        todo.setStartedAt(1100L);

        JobDialogOperations.beginExecution(def, todo);

        Map<String, Object> params = parseParams(def.getParamsJson());
        assertThat(JobDialogOperations.runHistoryFromParams(params)).hasSize(1);
        assertThat(JobDialogOperations.runHistoryFromParams(params).get(0))
                .containsEntry("status", "running")
                .containsEntry("sessionId", "ses_job_run1");
        assertThat(JobDialogOperations.lastRunFromParams(params)).containsEntry("status", "running");
        assertThat(JobDialogOperations.runCountFromParams(params)).isZero();
    }

    @Test
    void recordExecutionIncrementsRunCountOnlyOnTerminal() {
        JobDef def = new JobDef();
        def.setParamsJson("{\"agent\":\"build\",\"prompt\":\"x\"}");

        JobDialogOperations.recordExecution(def, "completed", 5000L, "ok");

        Map<String, Object> params = parseParams(def.getParamsJson());
        assertThat(JobDialogOperations.runCountFromParams(params)).isEqualTo(1);
        assertThat(JobDialogOperations.lastRunFromParams(params)).containsEntry("status", "completed");
        assertThat(JobDialogOperations.lastRunFromParams(params)).containsEntry("finishedAt", 5000);
        assertThat(JobDialogOperations.lastRunFromParams(params)).containsEntry("summary", "ok");
    }

    @Test
    void recordExecutionWithTodoPersistsRunHistory() {
        JobDef def = new JobDef();
        def.setParamsJson("{\"agent\":\"build\",\"prompt\":\"x\"}");
        JobTodo todo = new JobTodo();
        todo.setId("job_abc123");
        todo.setTriggerMode("once");
        todo.setFireAt(1000L);
        todo.setStartedAt(1100L);

        JobDialogOperations.recordExecution(def, todo, "completed", 5000L, "ok");

        Map<String, Object> params = parseParams(def.getParamsJson());
        assertThat(JobDialogOperations.runHistoryFromParams(params)).hasSize(1);
        assertThat(JobDialogOperations.runHistoryFromParams(params).get(0))
                .containsEntry("todoId", "job_abc123")
                .containsEntry("sessionId", "ses_job_abc123")
                .containsEntry("status", "completed");
    }

    @Test
    void preserveExecutionHistoryKeepsLastRunOnUpsert() {
        JobDef existing = new JobDef();
        existing.setParamsJson("""
                {"agent":"build","prompt":"x","_lastRun":{"status":"completed","finishedAt":9000},"_runCount":1}
                """);

        DialogJobSpec spec = new DialogJobSpec();
        spec.setName("weather-once");
        spec.setPrompt("写天气");
        spec.setWorkspaceDirectory("/tmp/ws");
        spec.setScheduleMode(DialogJobSpec.ScheduleMode.ONCE);
        spec.setOnceAtMs(8000L);
        spec.setEnabled(true);

        JobDef next = JobDialogOperations.buildDialogDef(spec, agent -> "workspace:/tmp/ws");
        JobDialogOperations.preserveExecutionHistory(next, existing);

        Map<String, Object> params = parseParams(next.getParamsJson());
        assertThat(JobDialogOperations.runCountFromParams(params)).isEqualTo(1);
        assertThat(JobDialogOperations.lastRunFromParams(params)).containsEntry("status", "completed");
        assertThat(JobDialogOperations.onceAtMsFromParams(params)).isEqualTo(8000L);
    }

    private static Map<String, Object> parseParams(String json) {
        try {
            return new com.fasterxml.jackson.databind.ObjectMapper()
                    .readValue(json, new com.fasterxml.jackson.core.type.TypeReference<>() {});
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    void pickLatestPrefersFinishedAt() {
        JobTodo older = new JobTodo();
        older.setId("a");
        older.setCreatedAt(1000);
        older.setFinishedAt(2000L);
        older.setStatus("completed");

        JobTodo newer = new JobTodo();
        newer.setId("b");
        newer.setCreatedAt(5000);
        newer.setFinishedAt(6000L);
        newer.setStatus("failed");

        assertThat(JobDialogOperations.pickLatest(List.of(older, newer)).getId()).isEqualTo("b");
    }

    @Test
    void countFinishedIncludesTerminalStatuses() {
        JobTodo completed = new JobTodo();
        completed.setStatus("completed");
        JobTodo running = new JobTodo();
        running.setStatus("running");
        JobTodo killed = new JobTodo();
        killed.setStatus("killed");

        assertThat(JobDialogOperations.countFinished(List.of(completed, running, killed))).isEqualTo(2);
    }
}
