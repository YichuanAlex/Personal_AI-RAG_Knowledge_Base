package com.winning.ihs.agentrt.tools.job;

import com.winning.ihs.agentrt.tools.base.ToolInfo;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.job.definition.JobDefRecord;
import com.winning.ihs.agentrt.job.definition.JobDefRepository;
import com.winning.ihs.agentrt.job.execute.JobHandlerRegistry;
import com.winning.ihs.agentrt.job.schedule.JobNextFireSupport;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 对话创建/更新 cron 任务（{@code source=dialog}，默认 {@code handler=prompt.run}）。
 */
public class JobScheduleTool extends JobTool {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static final String PROMPT_EN =
            "Create or update a scheduled background job for the current workspace. "
                    + "Uses handler prompt.run with agent + prompt. Cron: Spring 6-field (second minute hour day month weekday), "
                    + "e.g. 0 5 18 * * ? = daily 18:05:00, 0 0 8 * * ? = daily 08:00:00. "
                    + "Only whitelisted handlers are allowed.";

    private static final String PROMPT_ZH =
            "为当前工作区创建或更新定时后台任务。默认 handler 为 prompt.run，需提供 agent 与 prompt。"
                    + "cron 为 Spring 6 段（秒 分 时 日 月 周），如 0 5 18 * * ? 表示每天 18:05:00。仅允许白名单 handler。";

    private final JobDefRepository repository;
    private final JobHandlerRegistry handlerRegistry;

    public JobScheduleTool() {
        this(JobToolSupport.repository(), null);
    }

    public JobScheduleTool(JobDefRepository repository) {
        this(repository, null);
    }

    public JobScheduleTool(JobDefRepository repository, JobHandlerRegistry handlerRegistry) {
        this.repository = repository;
        this.handlerRegistry = handlerRegistry;
    }

    @Deprecated
    public static String prompt() {
        return legacyPrompt(PROMPT_EN, PROMPT_ZH);
    }


    @Override
    public ToolInfo info() {
        return infoFromPrompts(null, PROMPT_EN, PROMPT_ZH);
    }


    @Tool(name = "job_schedule",
            description = "Create or update a dialog-scoped scheduled job (cron). Default handler: prompt.run.")
    public Map<String, Object> jobSchedule(
            @ToolParam(description = "Job name (a-z0-9, dots, dashes)", required = true) String name,
            @ToolParam(description = "Cron expression (Spring 6-field)", required = true) String cron,
            @ToolParam(description = "Prompt text for prompt.run", required = true) String prompt,
            @ToolParam(description = "Agent name for prompt.run", required = false) String agent,
            @ToolParam(description = "Scope: workspace (default) or user", required = false) String scope,
            @ToolParam(description = "Handler name (default prompt.run)", required = false) String handler,
            @ToolParam(description = "Whether job is enabled", required = false) Boolean enabled) {
        if (!JobToolSupport.isEnabled() || repository == null) {
            return JobToolSupport.disabled();
        }
        if (name == null || name.isBlank()) {
            return JobToolSupport.error("name is required");
        }
        if (cron == null || cron.isBlank()) {
            return JobToolSupport.error("cron is required");
        }
        if (prompt == null || prompt.isBlank()) {
            return JobToolSupport.error("prompt is required");
        }
        String handlerName = handler != null && !handler.isBlank() ? handler.trim() : "prompt.run";
        if (!JobToolSupport.isHandlerAllowed(handlerName)) {
            return JobToolSupport.error("Handler not allowed: " + handlerName);
        }
        if (handlerRegistry != null && !handlerRegistry.contains(handlerName) && !"noop".equals(handlerName)) {
            return JobToolSupport.error("Handler not registered: " + handlerName);
        }

        String agentName = agent != null && !agent.isBlank() ? agent.trim()
                : AgentRTProp.INSTANCE.getDefaultAgent();
        String jobScope = "prompt.run".equals(handlerName)
                ? JobToolSupport.jobScopeForAgent(agentName)
                : JobToolSupport.resolveScope(scope);
        String jobKey = JobToolSupport.dialogJobKey(jobScope, name.trim());

        JobDef def = new JobDef();
        def.setJobKey(jobKey);
        def.setSource("dialog");
        def.setScope(jobScope);
        def.setName(name.trim());
        def.setDisplayName(name.trim());
        def.setHandler(handlerName);
        def.setRunMode("GLUE_PROMPT");
        def.setAgentCode(agentName);
        try {
            def.setParamsJson(JSON.writeValueAsString(Map.of("agent", agentName, "prompt", prompt)));
        } catch (Exception e) {
            return JobToolSupport.error("Failed to serialize params: " + e.getMessage());
        }
        def.setTriggerType("cron");
        def.setTriggerExpr(cron.trim());
        def.setTriggerTz("Asia/Shanghai");
        def.setRouteStrategy("any");
        def.setMisfireStrategy(JobDefRecord.MISFIRE_IGNORE);
        def.setBlockStrategy(JobDefRecord.BLOCK_SERIAL);
        def.setTimeoutSec(3600);
        def.setMaxRetries(1);
        def.setRetryIntervalSec(60);
        boolean wantEnabled = enabled == null || enabled;
        def.setEnabled(wantEnabled ? 1 : 0);
        def.setNextFireAt(JobNextFireSupport.initialNextFire(def, System.currentTimeMillis()));
        def.setVersion(1);

        repository.upsert(def);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("jobKey", jobKey);
        out.put("source", "dialog");
        out.put("handler", handlerName);
        out.put("scope", jobScope);
        out.put("enabled", def.getEnabled() == 1);
        out.put("output", "Scheduled job upserted: " + jobKey);
        return out;
    }
}
