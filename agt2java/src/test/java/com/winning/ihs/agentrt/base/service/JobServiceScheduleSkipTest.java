package com.winning.ihs.agentrt.base.service;

import com.winning.ihs.agentrt.job.config.JobProperties;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;

@Disabled("shouldSkipLegacySchedule方法已被移除")
class JobServiceScheduleSkipTest {

    @Test
    void skipsLegacyScheduleWhenClusterJobEnabled() throws Exception {
        JobProperties props = new JobProperties();
        props.setEnabled(true);
        JobService svc = new JobService(props);
        Method m = JobService.class.getDeclaredMethod("shouldSkipLegacySchedule");
        m.setAccessible(true);
        assertThat((Boolean) m.invoke(svc)).isTrue();
    }

    @Test
    void keepsLegacyScheduleWhenJobDisabled() throws Exception {
        JobProperties props = new JobProperties();
        props.setEnabled(false);
        JobService svc = new JobService(props);
        Method m = JobService.class.getDeclaredMethod("shouldSkipLegacySchedule");
        m.setAccessible(true);
        assertThat((Boolean) m.invoke(svc)).isFalse();
    }
}
