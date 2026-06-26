package com.winning.ihs.agentic.modules.automation;

import com.winning.ihs.agentic.common.exception.AppException;
import com.winning.ihs.agentic.modules.automation.dto.AutomationUpsertRequest;
import com.winning.ihs.agentic.modules.automation.dto.AutomationView;
import com.winning.ihs.agentrt.base.api.DialogJobSpec;
import com.winning.ihs.agentrt.base.api.JobApi;
import com.winning.ihs.agentrt.base.api.JobApiHolder;
import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.base.model.JobTodo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AutomationServiceTest {

    @Mock JobApi jobApi;

    private AutomationService service;

    @BeforeEach
    void setUp() {
        JobApiHolder.INSTANCE = jobApi;
        service = new AutomationService();
    }

    @AfterEach
    void tearDown() {
        JobApiHolder.INSTANCE = null;
    }

    @Test
    void listReturnsViewsFromDialogDefs() {
        JobDef def = dialogDef("dialog:workspace:/tmp/ws:daily", "daily");
        when(jobApi.listDialogDefs("/tmp/ws")).thenReturn(List.of(def));
        when(jobApi.countFinishedTodos(def.getJobKey())).thenReturn(2);
        when(jobApi.findLatestTodo(def.getJobKey())).thenReturn(null);

        List<AutomationView> views = service.list("/tmp/ws");

        assertThat(views).hasSize(1);
        assertThat(views.get(0).getJobKey()).isEqualTo(def.getJobKey());
        assertThat(views.get(0).getRunCount()).isEqualTo(2);
        assertThat(views.get(0).getScheduleLabel()).isEqualTo("每天 08:00");
    }

    @Test
    void listUsesStoredLastRunWhenTodoDeleted() {
        JobDef def = dialogDef("dialog:workspace:/tmp/ws:once-job", "once-job");
        def.setTriggerType("once");
        def.setTriggerExpr("");
        def.setParamsJson("""
                {"agent":"coordinator","prompt":"hello","_onceAtMs":1700000000000,
                "_lastRun":{"status":"completed","finishedAt":1700001000000,"summary":"done"},"_runCount":1}
                """);
        when(jobApi.listDialogDefs("/tmp/ws")).thenReturn(List.of(def));
        when(jobApi.countFinishedTodos(def.getJobKey())).thenReturn(0);
        when(jobApi.findLatestTodo(def.getJobKey())).thenReturn(null);

        List<AutomationView> views = service.list("/tmp/ws");

        assertThat(views.get(0).getOnceAtMs()).isEqualTo(1700000000000L);
        assertThat(views.get(0).getRunCount()).isEqualTo(1);
        assertThat(views.get(0).getLastRun()).isNotNull();
        assertThat(views.get(0).getLastRun().getStatus()).isEqualTo("completed");
    }

    @Test
    void listHandlesRunningTodoWithNullFinishedAt() {
        JobDef def = dialogDef("dialog:workspace:/tmp/ws:running", "running");
        JobTodo running = new JobTodo();
        running.setStatus("running");
        running.setFinishedAt(null);
        when(jobApi.listDialogDefs("/tmp/ws")).thenReturn(List.of(def));
        when(jobApi.countFinishedTodos(def.getJobKey())).thenReturn(0);
        when(jobApi.findLatestTodo(def.getJobKey())).thenReturn(running);

        List<AutomationView> views = service.list("/tmp/ws");

        assertThat(views.get(0).getLastRun()).isNotNull();
        assertThat(views.get(0).getLastRun().getStatus()).isEqualTo("running");
        assertThat(views.get(0).getLastRun().getFinishedAt()).isNull();
    }

    @Test
    void upsertBuildsDialogJobSpecWithUiOrigin() {
        JobDef saved = dialogDef("dialog:workspace:/tmp/ws:new-job", "new-job");
        when(jobApi.upsertDialogSchedule(any(DialogJobSpec.class))).thenReturn(saved);
        when(jobApi.countFinishedTodos(saved.getJobKey())).thenReturn(0);
        when(jobApi.findLatestTodo(saved.getJobKey())).thenReturn(null);

        AutomationUpsertRequest req = new AutomationUpsertRequest();
        req.setDirectory("/tmp/ws");
        req.setName("new-job");
        req.setDisplayName("新任务");
        req.setAgent("coordinator");
        req.setPrompt("do work");
        req.setScheduleMode("CRON");
        req.setCronExpr("0 0 9 * * ?");
        req.setEnabled(true);

        AutomationView view = service.upsert(req);

        ArgumentCaptor<DialogJobSpec> captor = ArgumentCaptor.forClass(DialogJobSpec.class);
        verify(jobApi).upsertDialogSchedule(captor.capture());
        DialogJobSpec spec = captor.getValue();
        assertThat(spec.getOrigin()).isEqualTo("ui");
        assertThat(spec.getWorkspaceDirectory()).isEqualTo("/tmp/ws");
        assertThat(view.getName()).isEqualTo("new-job");
    }

    @Test
    void listRunsBackfillsFromLastRunWhenHistoryEmpty() {
        JobDef def = dialogDef("dialog:workspace:/tmp/ws:legacy", "legacy");
        def.setParamsJson("""
                {"agent":"coordinator","prompt":"hello",
                "_lastRun":{"status":"completed","finishedAt":1700001000000,"summary":"done"},"_runCount":1}
                """);
        when(jobApi.getByKey(def.getJobKey())).thenReturn(def);
        when(jobApi.listAllTodosByJobKey(def.getJobKey())).thenReturn(List.of());

        var runs = service.listRuns(def.getJobKey(), 10);

        assertThat(runs).hasSize(1);
        assertThat(runs.get(0).getTodoId()).isEqualTo("legacy");
        assertThat(runs.get(0).getStatus()).isEqualTo("completed");
        assertThat(runs.get(0).getSummary()).isEqualTo("done");
    }

    @Test
    void throws503WhenJobApiUnavailable() {
        JobApiHolder.INSTANCE = null;

        assertThatThrownBy(() -> service.list("/tmp/ws"))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> assertThat(((AppException) ex).getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
    }

    private static JobDef dialogDef(String jobKey, String name) {
        JobDef def = new JobDef();
        def.setJobKey(jobKey);
        def.setSource("dialog");
        def.setScope("workspace:/tmp/ws");
        def.setName(name);
        def.setDisplayName(name);
        def.setHandler("prompt.run");
        def.setAgentCode("coordinator");
        def.setParamsJson("{\"agent\":\"coordinator\",\"prompt\":\"hello\"}");
        def.setTriggerType("cron");
        def.setTriggerExpr("0 0 8 * * ?");
        def.setTriggerTz("Asia/Shanghai");
        def.setEnabled(1);
        def.setCreatedAt(1000);
        def.setUpdatedAt(2000);
        def.setNextFireAt(3000);
        return def;
    }
}
