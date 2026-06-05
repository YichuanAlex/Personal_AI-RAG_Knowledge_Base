package com.winning.ihs.agentrt.core.job.execute.handler;

import com.winning.ihs.agentrt.core.job.execute.ExecutionContext;
import com.winning.ihs.agentrt.core.job.execute.HeadlessPromptRunner;
import com.winning.ihs.agentrt.core.job.execute.JobHandler;
import com.winning.ihs.agentrt.core.job.execute.JobResult;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class PromptRunJobHandler implements JobHandler {

    private final HeadlessPromptRunner headlessPromptRunner;

    public PromptRunJobHandler(HeadlessPromptRunner headlessPromptRunner) {
        this.headlessPromptRunner = headlessPromptRunner;
    }

    @Override
    public String handlerName() {
        return "prompt.run";
    }

    @Override
    public JobResult execute(ExecutionContext ctx) {
        Map<String, Object> params = HeadlessPromptRunner.parseParams(ctx.def());
        String agent = params.get("agent") != null ? String.valueOf(params.get("agent")) : ctx.def().getAgentCode();
        String prompt = params.get("prompt") != null ? String.valueOf(params.get("prompt")) : null;
        return headlessPromptRunner.run(ctx, agent, prompt);
    }
}
