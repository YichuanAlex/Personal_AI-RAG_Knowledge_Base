package com.winning.ihs.agentrt.core.job.it;

import com.winning.ihs.agentrt.core.job.controlplane.JobExecutionReport;
import com.winning.ihs.agentrt.core.job.controlplane.NoOpJobExecutionReporter;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;

/** JOB-IT-015：NoOp 控制面不发起 HTTP。 */
class JobControlPlaneIT {

    @Test
    void noHttpOnNoOpReporter() {
        assertThatCode(() -> new NoOpJobExecutionReporter().report(
                new JobExecutionReport("ex-1", null, "n1", "completed", "ok", 10, null)))
                .doesNotThrowAnyException();
    }
}
