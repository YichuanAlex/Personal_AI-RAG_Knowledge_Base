package com.winning.ihs.agentrt.core.memory.job;

import com.winning.ihs.agentrt.base.service.MemoryService;
import com.winning.ihs.agentrt.job.execute.ExecutionContext;
import com.winning.ihs.agentrt.job.execute.JobHandler;
import com.winning.ihs.agentrt.job.execute.JobResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class MemoryMaintainJob implements JobHandler {
    private static final Logger log = LoggerFactory.getLogger(MemoryMaintainJob.class);

    @Override
    public String handlerName() { return "memory.maintain"; }

    @Override
    public JobResult execute(ExecutionContext ctx) {
        if (MemoryService.INSTANCE == null) return JobResult.fail("MemoryService not initialized");
        log.info("MemoryMaintainJob started");
        try {
            int affected = MemoryService.INSTANCE.decayAndArchive();
            // TODO: 补充去重和补 embedding
            return JobResult.success("MemoryMaintainJob completed: " + affected + " records affected");
        } catch (Exception e) {
            log.error("MemoryMaintainJob failed: {}", e.getMessage());
            return JobResult.fail(e.getMessage());
        }
    }
}
