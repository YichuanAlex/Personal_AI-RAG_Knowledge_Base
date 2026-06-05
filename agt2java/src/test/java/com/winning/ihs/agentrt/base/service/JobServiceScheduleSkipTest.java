package com.winning.ihs.agentrt.base.service;

import com.winning.ihs.agentrt.core.job.config.JobProperties;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;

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
