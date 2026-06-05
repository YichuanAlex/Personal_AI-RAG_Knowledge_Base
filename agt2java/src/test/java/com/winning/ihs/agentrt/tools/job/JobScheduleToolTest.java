package com.winning.ihs.agentrt.tools.job;

import com.winning.ihs.agentrt.base.mapper.JobDefMapper;
import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.core.job.def.JobDefRepository;
import com.winning.ihs.agentrt.core.job.schedule.JobNextFireSupport;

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

    @Mock JobDefMapper mapper;

    private JobDefRepository repository;
    private JobScheduleTool tool;

    @BeforeEach
    void setUp() {
        JobToolSupport.setForceEnabled(true);
        repository = new JobDefRepository(mapper);
        tool = new JobScheduleTool(repository);
    }

    @AfterEach
    void tearDown() {
        JobToolSupport.setForceEnabled(null);
    }

    @Test
    void writesDialogDef() {
        Map<String, Object> result = tool.jobSchedule(
                "daily-ward-summary",
                "0 0 8 * * ?",
                "汇总昨日病区异常护理记录",
                "coordinator",
                "workspace",
                null,
                true);

        assertThat(result).doesNotContainKey("error");
        ArgumentCaptor<JobDef> captor = ArgumentCaptor.forClass(JobDef.class);
        verify(mapper).upsert(captor.capture());
        JobDef def = captor.getValue();
        assertThat(def.getSource()).isEqualTo("dialog");
        assertThat(def.getHandler()).isEqualTo("prompt.run");
        assertThat(def.getTriggerType()).isEqualTo("cron");
        assertThat(def.getTriggerExpr()).isEqualTo("0 0 8 * * ?");
        assertThat(def.getJobKey()).startsWith("dialog:workspace:");
        assertThat(def.getJobKey()).endsWith(":daily-ward-summary");
        assertThat(def.getNextFireAt()).isGreaterThan(System.currentTimeMillis() - 60_000);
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
        verify(mapper, never()).upsert(any());
    }
}
