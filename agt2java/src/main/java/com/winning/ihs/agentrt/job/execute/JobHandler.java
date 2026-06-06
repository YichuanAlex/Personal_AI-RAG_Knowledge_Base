package com.winning.ihs.agentrt.job.execute;

public interface JobHandler {
    String handlerName();
    JobResult execute(ExecutionContext ctx) throws Exception;
}
