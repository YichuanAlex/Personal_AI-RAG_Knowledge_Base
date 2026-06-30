package com.winning.ihs.agentic.modules.automation;

import com.winning.ihs.agentic.common.exception.AppException;
import com.winning.ihs.agentic.modules.automation.dto.AutomationUpsertRequest;
import com.winning.ihs.agentic.modules.automation.dto.AutomationView;
import com.winning.ihs.agentic.modules.automation.dto.AutomationYamlUpdateRequest;
import com.winning.ihs.agentic.modules.dgspace.DgspaceLocalJobService;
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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AutomationServiceTest {

    @Mock JobApi jobApi;
    @Mock DgspaceLocalJobService localJobService;

    private AutomationService service;

    @BeforeEach
    void setUp() {
        JobApiHolder.INSTANCE = jobApi;
        service = new AutomationService(localJobService);
    }

    @AfterEach
    void tearDown() {
        JobApiHolder.INSTANCE = null;
    }

    @Test
    void listReturnsViewsFromYamlCatalog() {
        DgspaceLocalJobService.LocalJobItem item = yamlItem("resource:workspace:agent-testbot:daily");
        when(localJobService.listAll()).thenReturn(List.of(item));
        when(jobApi.getByKey(item.jobKey())).thenReturn(null);

        List<AutomationView> views = service.list(null);

        assertThat(views).hasSize(1);
        assertThat(views.get(0).getJobKey()).isEqualTo(item.jobKey());
        assertThat(views.get(0).getOrigin()).isEqualTo("yaml");
        assertThat(views.get(0).getScopeLabel()).isEqualTo("testbot");
    }

    @Test
    void listMergesRuntimeStateFromJobApi() {
        DgspaceLocalJobService.LocalJobItem item = yamlItem("resource:workspace:agent-testbot:daily");
        JobDef runtime = dialogDef(item.jobKey(), "daily");
        runtime.setSource("resource");
        runtime.setNextFireAt(123L);
        runtime.setEnabled(1);
        when(localJobService.listAll()).thenReturn(List.of(item));
        when(jobApi.getByKey(item.jobKey())).thenReturn(runtime);
        when(jobApi.countFinishedTodos(item.jobKey())).thenReturn(3);
        when(jobApi.findLatestTodo(item.jobKey())).thenReturn(null);

        AutomationView view = service.list(null).get(0);

        assertThat(view.getNextFireAt()).isEqualTo(123L);
        assertThat(view.getRunCount()).isEqualTo(3);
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
        req.setDisplayName("New Job");
        req.setAgent("build");
        req.setPrompt("hello");
        req.setScheduleMode("CRON");
        req.setCronExpr("0 0 8 * * ?");
        req.setEnabled(true);

        service.upsert(req);

        ArgumentCaptor<DialogJobSpec> captor = ArgumentCaptor.forClass(DialogJobSpec.class);
        verify(jobApi).upsertDialogSchedule(captor.capture());
        assertThat(captor.getValue().getOrigin()).isEqualTo("ui");
    }

    @Test
    void listRunsReadsRunHistoryForYamlJobs() {
        String jobKey = "resource:workspace:agent-testbot:daily";
        DgspaceLocalJobService.LocalJobItem item = yamlItem(jobKey);
        JobDef runtime = dialogDef(jobKey, "daily");
        runtime.setSource("resource");
        runtime.setParamsJson("""
                {"agent":"testbot","prompt":"run","_runHistory":[{"todoId":"t1","sessionId":"ses_job_t1",\
                "status":"completed","finishedAt":5000,"summary":"ok"}]}
                """);
        when(localJobService.requireByJobKey(jobKey)).thenReturn(item);
        when(jobApi.getByKey(jobKey)).thenReturn(runtime);
        when(jobApi.listAllTodosByJobKey(jobKey)).thenReturn(List.of());

        var runs = service.listRuns(jobKey, 10);

        assertThat(runs).hasSize(1);
        assertThat(runs.get(0).getTodoId()).isEqualTo("t1");
        assertThat(runs.get(0).getSessionId()).isEqualTo("ses_job_t1");
        assertThat(runs.get(0).getStatus()).isEqualTo("completed");
    }

    @Test
    void enableUpdatesYamlFile() throws Exception {
        service.enable("resource:workspace:agent-testbot:daily", false);
        verify(localJobService).setEnabled("resource:workspace:agent-testbot:daily", false);
    }

    @Test
    void updateYamlWritesMaterialFile() throws Exception {
        String jobKey = "resource:workspace:agent-composer:job";
        DgspaceLocalJobService.LocalJobItem item = yamlItem(jobKey);
        when(localJobService.requireByJobKey(jobKey)).thenReturn(item);
        when(localJobService.updateContent(eq(jobKey), any())).thenReturn(item);
        when(jobApi.getByKey(jobKey)).thenReturn(null);

        AutomationYamlUpdateRequest req = new AutomationYamlUpdateRequest();
        req.setJobKey(jobKey);
        req.setDisplayName("古典改编流行日报");
        req.setPrompt("每日改编任务");
        req.setScheduleMode("CRON");
        req.setCronExpr("0 0 9 * * ?");
        req.setEnabled(true);

        AutomationView view = service.updateYaml(req);

        assertThat(view.getOrigin()).isEqualTo("yaml");
        verify(localJobService).updateContent(eq(jobKey), any(DgspaceLocalJobService.YamlJobUpdate.class));
    }

    private static DgspaceLocalJobService.LocalJobItem yamlItem(String jobKey) {
        return new DgspaceLocalJobService.LocalJobItem(
                jobKey,
                "daily",
                "Daily Job",
                "desc",
                "testbot",
                "run test",
                "workspace:agent-testbot",
                "testbot",
                null,
                "/tmp/material/agents/testbot/.agent/jobs/daily.job.yaml",
                "agents/testbot/.agent/jobs/daily.job.yaml",
                true,
                "cron",
                "0 0 2 * * ?",
                1700000000000L
        );
    }

    private static JobDef dialogDef(String jobKey, String name) {
        JobDef def = new JobDef();
        def.setJobKey(jobKey);
        def.setSource("dialog");
        def.setScope("workspace:/tmp/ws");
        def.setName(name);
        def.setDisplayName(name);
        def.setHandler("prompt.run");
        def.setTriggerType("cron");
        def.setTriggerExpr("0 0 8 * * ?");
        def.setEnabled(1);
        def.setCreatedAt(1L);
        def.setUpdatedAt(2L);
        def.setParamsJson("{\"agent\":\"build\",\"prompt\":\"hello\"}");
        return def;
    }
}
