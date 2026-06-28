package com.winning.ihs.agentrt.tools.job;

import com.winning.ihs.agentrt.tools.base.ToolInfo;

import com.winning.ihs.agentrt.base.api.JobApi;
import com.winning.ihs.agentrt.base.api.JobApiHolder;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.Map;

/** 恢复已暂停的任务 — 通过 JobApi 支持 DB + Disk 双模式。 */
public class JobResumeTool extends JobTool {
    private static final String PROMPT_EN = "Resume a paused scheduled job definition in the current workspace.";
    private static final String PROMPT_ZH = "恢复当前工作区内已暂停的定时任务定义。";

    public JobResumeTool() {}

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
        JobApi api = JobApiHolder.INSTANCE;
        if (!JobToolSupport.isEnabled() || api == null) {
            return JobToolSupport.disabled();
        }
        if (jobKey == null || jobKey.isBlank()) {
            return JobToolSupport.error("jobKey is required");
        }
        String key = JobToolSupport.resolveJobKey(jobKey).orElse(null);
        if (key == null) {
            return JobToolSupport.error("Job not found: " + jobKey.trim());
        }
        if (com.winning.ihs.agentrt.chat.resolve.BuiltinJobRegistry.INSTANCE != null
                && com.winning.ihs.agentrt.chat.resolve.BuiltinJobRegistry.INSTANCE.isBuiltin(key)) {
            return JobToolSupport.error("内置 job 不能通过 job_resume 控制，请修改对应参数（参见 <job-rules> 第 7 条）");
        }
        api.enableDef(key, true);
        com.winning.ihs.agentrt.chat.resolve.JobPrompt.invalidate();
        return Map.of("jobKey", key, "enabled", true, "output", "Job resumed: " + key);
    }
}
