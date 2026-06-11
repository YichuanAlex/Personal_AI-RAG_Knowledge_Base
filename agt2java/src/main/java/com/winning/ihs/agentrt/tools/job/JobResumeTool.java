package com.winning.ihs.agentrt.tools.job;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.job.definition.JobDefRepository;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.Map;

/** 恢复已暂停的任务。 */
public class JobResumeTool {

    private final JobDefRepository repository;

    public JobResumeTool() {
        this(JobToolSupport.repository());
    }

    public JobResumeTool(JobDefRepository repository) {
        this.repository = repository;
    }

    public static String prompt() {
        return "zh".equals(AgentRTProp.INSTANCE.getLanguage())
                ? "恢复指定任务。jobKey 可传完整 job_key 或当前工作区内的任务名。"
                : "Resume a paused job by canonical job_key or task name (enabled=true).";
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
