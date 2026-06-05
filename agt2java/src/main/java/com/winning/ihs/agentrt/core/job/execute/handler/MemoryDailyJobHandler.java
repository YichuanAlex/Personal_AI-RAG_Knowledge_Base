package com.winning.ihs.agentrt.core.job.execute.handler;

import com.winning.ihs.agentrt.base.service.JobService;
import com.winning.ihs.agentrt.core.job.execute.ExecutionContext;
import com.winning.ihs.agentrt.core.job.execute.JobHandler;
import com.winning.ihs.agentrt.core.job.execute.JobResult;
import org.springframework.stereotype.Component;

@Component
public class MemoryDailyJobHandler implements JobHandler {

    @Override
    public String handlerName() {
        return "memory.daily";
    }

    @Override
    public JobResult execute(ExecutionContext ctx) {
        JobService svc = JobService.INSTANCE;
        if (svc == null) {
            return JobResult.fail("JobService not initialized");
        }
        svc.runDaily();
        return JobResult.success("memory daily completed");
    }
}
