package com.winning.ihs.agentrt.tools.job;

import com.winning.ihs.agentrt.tools.base.ToolInfo;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.base.api.JobApi;
import com.winning.ihs.agentrt.base.api.JobApiHolder;
import com.winning.ihs.agentrt.base.model.JobDef;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 列出当前 workspace 可见的任务定义 — 通过 JobApi 支持 DB + Disk 双模式。 */
public class JobListTool extends JobTool {
    private static final ObjectMapper JSON = new ObjectMapper();

    private static final String PROMPT_EN = "List scheduled job definitions visible in the current workspace.";
    private static final String PROMPT_ZH = "列出当前工作区已注册的后台任务定义。";

    public JobListTool() {}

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
        JobApi api = JobApiHolder.INSTANCE;
        if (!JobToolSupport.isEnabled() || api == null) {
            return JobToolSupport.disabled();
        }
        int max = limit != null && limit > 0 ? Math.min(limit, 200) : 50;
        List<JobDef> defs = JobToolSupport.listVisibleDefs(api);
        if (defs.size() > max) {
            defs = defs.subList(0, max);
        }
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
            row.put("scope", def.getScope());
            if (def.getNextFireAt() > 0) {
                row.put("nextFireAt", def.getNextFireAt());
            }
            rows.add(row);
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("scopes", JobToolSupport.visibleJobScopes());
        payload.put("count", rows.size());
        payload.put("jobs", rows);
        try {
            String output = JSON.writerWithDefaultPrettyPrinter().writeValueAsString(payload);
            payload.put("output", output);
        } catch (Exception e) {
            payload.put("output", "Found " + rows.size() + " job definition(s) visible in current workspace");
        }
        return payload;
    }
}
