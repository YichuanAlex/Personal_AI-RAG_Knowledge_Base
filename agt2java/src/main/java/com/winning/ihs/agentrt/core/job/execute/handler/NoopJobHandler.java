package com.winning.ihs.agentrt.core.job.execute.handler;

import com.winning.ihs.agentrt.core.job.execute.ExecutionContext;
import com.winning.ihs.agentrt.core.job.execute.JobHandler;
import com.winning.ihs.agentrt.core.job.execute.JobResult;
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
