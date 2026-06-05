package com.winning.ihs.agentrt.core.job.execute;

public interface JobHandler {
    String handlerName();
    JobResult execute(ExecutionContext ctx) throws Exception;
}
