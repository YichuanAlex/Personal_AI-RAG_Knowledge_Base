package com.winning.ihs.agentrt.core.job.controlplane;

import org.springframework.stereotype.Component;

@Component
public class NoOpJobExecutionReporter implements JobExecutionReporter {
    @Override
    public void report(JobExecutionReport report) {
        // agentcc 对接预留
    }
}
