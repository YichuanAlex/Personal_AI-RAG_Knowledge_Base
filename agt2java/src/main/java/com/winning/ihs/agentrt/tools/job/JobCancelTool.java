package com.winning.ihs.agentrt.tools.job;

import com.winning.ihs.agentrt.base.mapper.MapperHolder;
import com.winning.ihs.agentrt.base.model.JobTodo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.job.definition.JobDefRepository;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 取消 pending/running todo；{@code deleteDef=true} 时从库中删除 {@code agentrt_job_def} 行。 */
public class JobCancelTool {

    private final JobDefRepository repository;

    public JobCancelTool() {
        this(JobToolSupport.repository());
    }

    public JobCancelTool(JobDefRepository repository) {
        this.repository = repository;
    }

    public static String prompt() {
        return "zh".equals(AgentRTProp.INSTANCE.getLanguage())
                ? "取消指定任务的 pending/running todo。jobKey 可传完整 job_key 或任务名（如 daily-mini-game）。要从数据库删除任务定义，必须传 deleteDef=true。"
                : "Cancel pending/running todos. jobKey accepts canonical job_key or task name in current workspace. Pass deleteDef=true to DELETE job_def.";
    }

    @Tool(name = "job_cancel",
            description = "Cancel pending/running todos for job_key. Set deleteDef=true to DELETE agentrt_job_def (not just disable).")
    public Map<String, Object> jobCancel(
            @ToolParam(description = "Canonical job_key or task name (e.g. daily-mini-game)", required = true) String jobKey,
            @ToolParam(description = "If true, DELETE job_def row from DB", required = false) Boolean deleteDef) {
        if (!JobToolSupport.isEnabled() || repository == null) {
            return JobToolSupport.disabled();
        }
        if (jobKey == null || jobKey.isBlank()) {
            return JobToolSupport.error("jobKey is required");
        }
        String key = JobToolSupport.resolveJobKey(repository, jobKey)
                .orElse(null);
        if (key == null) {
            return JobToolSupport.error("Job not found: " + jobKey.trim()
                    + " (use job_list for canonical jobKey in scope " + JobToolSupport.workspaceScope() + ")");
        }
        int killed = killTodos(key);
        boolean removeDef = Boolean.TRUE.equals(deleteDef);
        boolean defDeleted = false;
        if (removeDef) {
            defDeleted = repository.delete(key);
            if (!defDeleted) {
                return JobToolSupport.error("Failed to delete job_def: " + key);
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("jobKey", key);
        out.put("killedTodos", killed);
        out.put("deleteDef", removeDef);
        out.put("defDeleted", defDeleted);
        out.put("output", removeDef
                ? "Deleted job_def and cancelled " + killed + " todo(s): " + key
                : "Cancelled " + killed + " todo(s) for " + key + " (def kept; use deleteDef=true to remove def)");
        return out;
    }

    private static int killTodos(String jobKey) {
        if (MapperHolder.INSTANCE == null || MapperHolder.INSTANCE.jobTodoMapper == null) {
            return 0;
        }
        int killed = 0;
        List<JobTodo> pending = MapperHolder.INSTANCE.jobTodoMapper.listPendingByJobKey(jobKey);
        for (JobTodo todo : pending) {
            MapperHolder.INSTANCE.jobTodoMapper.updateStatus(todo.getId(), "killed");
            killed++;
        }
        List<JobTodo> running = MapperHolder.INSTANCE.jobTodoMapper.listRunningByJobKey(jobKey);
        for (JobTodo todo : running) {
            MapperHolder.INSTANCE.jobTodoMapper.updateStatus(todo.getId(), "killed");
            killed++;
        }
        return killed;
    }
}
