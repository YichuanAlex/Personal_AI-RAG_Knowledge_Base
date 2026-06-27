package com.winning.ihs.agentrt.tools.job;

import com.winning.ihs.agentrt.base.api.DialogJobSpec;
import com.winning.ihs.agentrt.base.api.JobApi;
import com.winning.ihs.agentrt.base.api.JobApiHolder;
import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.core.project.Instance;
import com.winning.ihs.agentrt.job.schedule.JobNextFireSupport;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class JobScheduleToolTest {

    @Mock JobApi jobApi;

    private JobScheduleTool tool;

    @BeforeEach
    void setUp() {
        JobToolSupport.setForceEnabled(true);
        JobApiHolder.INSTANCE = jobApi;
        tool = new JobScheduleTool();
    }

    @AfterEach
    void tearDown() {
        JobToolSupport.setForceEnabled(null);
        JobApiHolder.INSTANCE = null;
    }

    @Test
    void writesDialogDef() {
        JobDef saved = new JobDef();
        saved.setJobKey("dialog:workspace:/tmp:daily-ward-summary");
        saved.setSource("dialog");
        saved.setHandler("prompt.run");
        saved.setTriggerType("cron");
        saved.setTriggerExpr("0 0 8 * * ?");
        saved.setNextFireAt(System.currentTimeMillis() + 3600_000);
        when(jobApi.upsertDialogSchedule(any(DialogJobSpec.class))).thenReturn(saved);

        Map<String, Object> result = tool.jobSchedule(
                "daily-ward-summary",
                "0 0 8 * * ?",
                "汇总昨日病区异常护理记录",
                "coordinator",
                "workspace",
                null,
                true);

        assertThat(result).doesNotContainKey("error");
        ArgumentCaptor<DialogJobSpec> captor = ArgumentCaptor.forClass(DialogJobSpec.class);
        verify(jobApi).upsertDialogSchedule(captor.capture());
        DialogJobSpec spec = captor.getValue();
        assertThat(spec.getName()).isEqualTo("daily-ward-summary");
        assertThat(spec.getAgent()).isEqualTo("coordinator");
        assertThat(spec.getPrompt()).isEqualTo("汇总昨日病区异常护理记录");
        assertThat(spec.getCronExpr()).isEqualTo("0 0 8 * * ?");
        assertThat(spec.getOrigin()).isEqualTo("conversation");
        assertThat(spec.getWorkspaceDirectory()).isEqualTo(Instance.directory());
    }

    @Test
    void nextFireAlignsWithCronNotImmediate() {
        ZonedDateTime noon = ZonedDateTime.of(2026, 6, 4, 12, 0, 0, 0, ZoneId.of("Asia/Shanghai"));
        long now = noon.toInstant().toEpochMilli();
        JobDef probe = new JobDef();
        probe.setTriggerType("cron");
        probe.setTriggerExpr("0 55 18 * * ?");
        probe.setTriggerTz("Asia/Shanghai");
        long expected = JobNextFireSupport.initialNextFire(probe, now);
        ZonedDateTime z = Instant.ofEpochMilli(expected).atZone(ZoneId.of("Asia/Shanghai"));
        assertThat(z.getHour()).isEqualTo(18);
        assertThat(z.getMinute()).isEqualTo(55);
    }

    @Test
    void deniesNonWhitelistedHandler() {
        Map<String, Object> result = tool.jobSchedule(
                "evil-job",
                "0 0 1 * * ?",
                "do bad things",
                "coordinator",
                "workspace",
                "evil",
                true);

        assertThat(result).containsKey("error");
        verify(jobApi, never()).upsertDialogSchedule(any());
    }
}
