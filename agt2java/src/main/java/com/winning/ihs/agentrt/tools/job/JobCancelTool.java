package com.winning.ihs.agentrt.tools.job;

import com.winning.ihs.agentrt.tools.base.ToolInfo;

import com.winning.ihs.agentrt.base.api.JobApi;
import com.winning.ihs.agentrt.base.api.JobApiHolder;
import com.winning.ihs.agentrt.base.model.JobTodo;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 取消 pending/running todo；{@code deleteDef=true} 时删除 JobDef — 通过 JobApi 支持 DB + Disk 双模式。 */
public class JobCancelTool extends JobTool {
    private static final String PROMPT_EN = "Cancel a running or scheduled job instance.";
    private static final String PROMPT_ZH = "取消正在运行或已调度的任务实例。";

    public JobCancelTool() {}

    @Deprecated
    public static String prompt() {
        return legacyPrompt(PROMPT_EN, PROMPT_ZH);
    }

    @Override
    public ToolInfo info() {
        return infoFromPrompts(null, PROMPT_EN, PROMPT_ZH);
    }

    @Tool(name = "job_cancel",
            description = "Cancel pending/running todos for job_key. Set deleteDef=true to remove job definition entirely.")
    public Map<String, Object> jobCancel(
            @ToolParam(description = "Canonical job_key or task name (e.g. daily-mini-game)", required = true) String jobKey,
            @ToolParam(description = "If true, DELETE job definition", required = false) Boolean deleteDef) {
        JobApi api = JobApiHolder.INSTANCE;
        if (!JobToolSupport.isEnabled() || api == null) {
            return JobToolSupport.disabled();
        }
        if (jobKey == null || jobKey.isBlank()) {
            return JobToolSupport.error("jobKey is required");
        }
        String key = JobToolSupport.resolveJobKey(jobKey).orElse(null);
        if (key == null) {
            return JobToolSupport.error("Job not found: " + jobKey.trim()
                    + " (use job_list for canonical jobKey in scope " + JobToolSupport.workspaceScope() + ")");
        }
        if (com.winning.ihs.agentrt.chat.resolve.BuiltinJobRegistry.INSTANCE != null
                && com.winning.ihs.agentrt.chat.resolve.BuiltinJobRegistry.INSTANCE.isBuiltin(key)) {
            return JobToolSupport.error("内置 job 不能通过 job_cancel 删除，请修改对应参数（参见 <job-rules> 第 7 条）");
        }
        int killed = killTodos(api, key);
        boolean removeDef = Boolean.TRUE.equals(deleteDef);
        boolean defDeleted = false;
        if (removeDef) {
            defDeleted = api.removeDef(key);
            if (!defDeleted) {
                return JobToolSupport.error("Failed to delete job_def: " + key);
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("jobKey", key);
        out.put("killedTodos", killed);
        out.put("deleteDef", removeDef);
        out.put("defDeleted", defDeleted);
        com.winning.ihs.agentrt.chat.resolve.JobPrompt.invalidate();
        out.put("output", removeDef
                ? "Deleted job_def and cancelled " + killed + " todo(s): " + key
                : "Cancelled " + killed + " todo(s) for " + key + " (def kept; use deleteDef=true to remove def)");
        return out;
    }

    /** 批量 kill pending + running todos — 通过 JobApi（DB 和 Disk 均可用） */
    private static int killTodos(JobApi api, String jobKey) {
        int killed = 0;
        // kill pending todos
        List<JobTodo> pending = api.listTodosByJobKey(jobKey);
        for (JobTodo todo : pending) {
            if ("pending".equals(todo.getStatus())) {
                api.killTodo(todo.getId());
                killed++;
            }
        }
        // kill running todos
        List<JobTodo> running = api.listRunningTodos();
        for (JobTodo todo : running) {
            if (jobKey.equals(todo.getJobKey())) {
                api.killTodo(todo.getId());
                killed++;
            }
        }
        return killed;
    }
}
