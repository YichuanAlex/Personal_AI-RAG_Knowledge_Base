package com.winning.ihs.agentrt.job.execute;

import com.winning.ihs.agentrt.base.service.JobService;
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
