package com.winning.ihs.agentrt.tools.job;

import com.winning.ihs.agentrt.tools.base.ToolInfo;

import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.job.definition.JobDefRepository;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 列出当前 workspace 可见的任务定义。 */
public class JobListTool extends JobTool {
    private static final String PROMPT_EN = "List scheduled job definitions visible in the current workspace.";
    private static final String PROMPT_ZH = "列出当前工作区已注册的后台任务定义。";


    private final JobDefRepository repository;

    public JobListTool() {
        this(JobToolSupport.repository());
    }

    public JobListTool(JobDefRepository repository) {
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


    @Tool(name = "job_list", description = "List job definitions for the current workspace scope.")
    public Map<String, Object> jobList(
            @ToolParam(description = "Max results (default 50)", required = false) Integer limit) {
        if (!JobToolSupport.isEnabled() || repository == null) {
            return JobToolSupport.disabled();
        }
        int max = limit != null && limit > 0 ? Math.min(limit, 200) : 50;
        String scope = JobToolSupport.workspaceScope();
        List<JobDef> defs = repository.listByScope(scope, max);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (JobDef def : defs) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("jobKey", def.getJobKey());
            row.put("name", def.getName());
            row.put("handler", def.getHandler());
            row.put("enabled", def.getEnabled() == 1);
            row.put("triggerType", def.getTriggerType());
            row.put("triggerExpr", def.getTriggerExpr());
            row.put("source", def.getSource());
            rows.add(row);
        }
        return Map.of(
                "scope", scope,
                "count", rows.size(),
                "jobs", rows,
                "output", "Found " + rows.size() + " job definition(s) in scope " + scope);
    }
}
