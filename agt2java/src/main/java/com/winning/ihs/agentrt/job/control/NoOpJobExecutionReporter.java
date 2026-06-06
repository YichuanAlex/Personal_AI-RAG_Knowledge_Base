package com.winning.ihs.agentrt.job.control;

import org.springframework.stereotype.Component;

@Component
public class NoOpJobExecutionReporter implements JobExecutionReporter {
    @Override
    public void report(JobExecutionReport report) {
        // agentcc 对接预留
    }
}
