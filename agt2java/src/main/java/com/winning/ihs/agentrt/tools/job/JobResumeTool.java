package com.winning.ihs.agentrt.tools.job;

import com.winning.ihs.agentrt.tools.base.ToolInfo;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.job.definition.JobDefRepository;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.Map;

/** 恢复已暂停的任务。 */
public class JobResumeTool extends JobTool {
    private static final String PROMPT_EN = "Resume a paused scheduled job definition in the current workspace.";
    private static final String PROMPT_ZH = "恢复当前工作区内已暂停的定时任务定义。";


    private final JobDefRepository repository;

    public JobResumeTool() {
        this(JobToolSupport.repository());
    }

    public JobResumeTool(JobDefRepository repository) {
        this.repository = repository;
    }

    @Deprecated
    public static String prompt() {
        return legacyPrompt(PROMPT_EN, PROMPT_ZH);
    }


    @Override
    public ToolInfo info() {
        return infoFromPrompts(null, PROMPT_EN, PROMPT_ZH);
    }


    @Tool(name = "job_resume", description = "Resume a paused job (enabled=true).")
    public Map<String, Object> jobResume(
            @ToolParam(description = "Canonical job_key or task name", required = true) String jobKey) {
        if (!JobToolSupport.isEnabled() || repository == null) {
            return JobToolSupport.disabled();
        }
        if (jobKey == null || jobKey.isBlank()) {
            return JobToolSupport.error("jobKey is required");
        }
        String key = JobToolSupport.resolveJobKey(repository, jobKey).orElse(null);
        if (key == null) {
            return JobToolSupport.error("Job not found: " + jobKey.trim());
        }
        repository.setEnabled(key, true);
        return Map.of("jobKey", key, "enabled", true, "output", "Job resumed: " + key);
    }
}
