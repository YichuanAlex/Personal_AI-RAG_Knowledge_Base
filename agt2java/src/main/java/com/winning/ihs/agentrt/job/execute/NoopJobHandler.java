package com.winning.ihs.agentrt.job.execute;

import org.springframework.stereotype.Component;

@Component
public class NoopJobHandler implements JobHandler {

    @Override
    public String handlerName() {
        return "noop";
    }

    @Override
    public JobResult execute(ExecutionContext ctx) {
        return JobResult.success("noop");
    }
}
