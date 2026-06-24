package com.winning.ihs.agentrt.tools.job;

import com.winning.ihs.agentrt.tools.base.ToolInfo;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.job.definition.JobDefRepository;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.Map;

/** 暂停任务（enabled=0）。 */
public class JobPauseTool extends JobTool {
    private static final String PROMPT_EN = "Pause a scheduled job definition in the current workspace.";
    private static final String PROMPT_ZH = "暂停当前工作区内的定时任务定义。";


    private final JobDefRepository repository;

    public JobPauseTool() {
        this(JobToolSupport.repository());
    }

    public JobPauseTool(JobDefRepository repository) {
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


    @Tool(name = "job_pause", description = "Pause a scheduled job (enabled=false).")
    public Map<String, Object> jobPause(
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
        repository.setEnabled(key, false);
        return Map.of("jobKey", key, "enabled", false, "output", "Job paused: " + key);
    }
}
