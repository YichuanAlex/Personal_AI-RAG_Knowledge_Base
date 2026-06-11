package com.winning.ihs.agentrt.tools.job;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.job.definition.JobDefRepository;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.Map;

/** 暂停任务（enabled=0）。 */
public class JobPauseTool {

    private final JobDefRepository repository;

    public JobPauseTool() {
        this(JobToolSupport.repository());
    }

    public JobPauseTool(JobDefRepository repository) {
        this.repository = repository;
    }

    public static String prompt() {
        return "zh".equals(AgentRTProp.INSTANCE.getLanguage())
                ? "暂停指定任务。jobKey 可传完整 job_key 或当前工作区内的任务名。"
                : "Pause a job by canonical job_key or task name (sets enabled=false).";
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
