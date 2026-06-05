package com.winning.ihs.agentrt.core.job.controlplane;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;

class NoOpJobControlPlaneTest {

    @Test
    void reporterDoesNotThrow() {
        NoOpJobExecutionReporter reporter = new NoOpJobExecutionReporter();
        JobExecutionReport report = new JobExecutionReport(
                "todo-1", null, "node-1", "completed", "ok", 100, null);
        assertThatCode(() -> reporter.report(report)).doesNotThrowAnyException();
    }
}
