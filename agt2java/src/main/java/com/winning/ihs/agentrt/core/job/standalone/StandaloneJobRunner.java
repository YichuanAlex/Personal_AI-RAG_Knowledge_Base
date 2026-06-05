package com.winning.ihs.agentrt.core.job.standalone;

import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.base.model.JobTodo;
import com.winning.ihs.agentrt.core.job.execute.ExecutionContext;
import com.winning.ihs.agentrt.core.job.execute.JobHandler;
import com.winning.ihs.agentrt.core.agtjob.JobLogFactory;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.job.execute.JobHandlerRegistry;
import com.winning.ihs.agentrt.core.job.execute.JobResult;
import com.winning.ihs.agentrt.core.storage.RunDirResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * standalone 降级执行：从内存队列拉取 due 任务并调用 Handler，不写 agentrt_job_* 表。
 */
@Component
public class StandaloneJobRunner {

    private static final Logger log = LoggerFactory.getLogger(StandaloneJobRunner.class);

    private final StandaloneJobQueue queue;
    private final JobHandlerRegistry handlerRegistry;

    public StandaloneJobRunner(StandaloneJobQueue queue, JobHandlerRegistry handlerRegistry) {
        this.queue = queue;
        this.handlerRegistry = handlerRegistry;
    }

    /** @return 本 tick 执行的任务数 */
    public int tick() {
        StandaloneJobQueue.QueuedJob item = queue.pollDue(System.currentTimeMillis());
        if (item == null) {
            return 0;
        }
        JobDef def = item.def();
        JobHandler handler = handlerRegistry.get(def.getHandler()).orElse(null);
        if (handler == null) {
            log.warn("standalone skip unknown handler {}", def.getHandler());
            return 0;
        }
        JobTodo todo = new JobTodo();
        todo.setId("job_std_" + queue.nextSequence());
        todo.setJobKey(def.getJobKey());
        todo.setFireAt(item.fireAtMs());
        todo.setStatus("running");
        try {
            JobResult result = handler.execute(new ExecutionContext(todo, def, "standalone"));
            log.info("standalone job {} -> {}", def.getJobKey(), result.status());
            appendStandaloneJobLog(def.getJobKey(), result.status().name(), result.summary());
        } catch (Exception e) {
            log.warn("standalone job {} failed: {}", def.getJobKey(), e.getMessage());
            appendStandaloneJobLog(def.getJobKey(), "FAIL", e.getMessage());
        }
        return 1;
    }

    private void appendStandaloneJobLog(String jobKey, String status, String message) {
        try {
            var dir = RunDirResolver.resolveJobLogDir(AgentRTProp.INSTANCE).toString();
            var config = new JobLogFactory.JobLogConfig(true, dir, "cronjob.log");
            JobLogFactory.get(config).append("INFO", "standalone " + jobKey + " " + status + " " + message, null);
        } catch (Exception e) {
            log.debug("standalone jobLog append skipped: {}", e.getMessage());
        }
    }
}
