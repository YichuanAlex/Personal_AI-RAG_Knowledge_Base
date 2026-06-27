package com.winning.ihs.agentrt.job.execute;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.base.model.JobDef;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.UUID;

/**
 * prompt.run 无 UI 执行：系统 session（{@code ses_job_*}）+ MainLoop。
 * 委托 {@link DialogJobPromptRunner}。
 */
@Component
public class HeadlessPromptRunner {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final DialogJobPromptRunner dialogJobPromptRunner;

    public HeadlessPromptRunner(DialogJobPromptRunner dialogJobPromptRunner) {
        this.dialogJobPromptRunner = dialogJobPromptRunner;
    }

    public JobResult run(ExecutionContext ctx, String agent, String prompt) {
        return dialogJobPromptRunner.run(ctx, agent, prompt);
    }

    public static Map<String, Object> parseParams(JobDef def) {
        if (def == null || def.getParamsJson() == null || def.getParamsJson().isBlank()) {
            return Map.of();
        }
        try {
            return JSON.readValue(def.getParamsJson(), new TypeReference<>() {});
        } catch (Exception e) {
            return Map.of();
        }
    }

    public static String jobSessionId(String todoId) {
        String base = todoId != null ? todoId.replace("job_", "") : UUID.randomUUID().toString().replace("-", "");
        if (base.length() > 22) {
            base = base.substring(0, 22);
        }
        return "ses_job_" + base;
    }
}
