package com.winning.ihs.agentrt.core.job.execute.handler;

import com.winning.ihs.agentrt.base.service.JobService;
import com.winning.ihs.agentrt.core.job.execute.ExecutionContext;
import com.winning.ihs.agentrt.core.job.execute.JobHandler;
import com.winning.ihs.agentrt.core.job.execute.JobResult;
import org.springframework.stereotype.Component;

@Component
public class MemoryLongTermJobHandler implements JobHandler {

    @Override
    public String handlerName() {
        return "memory.longTerm";
    }

    @Override
    public JobResult execute(ExecutionContext ctx) {
        JobService svc = JobService.INSTANCE;
        if (svc == null) {
            return JobResult.fail("JobService not initialized");
        }
        svc.runLongTerm();
        return JobResult.success("memory longTerm completed");
    }
}
