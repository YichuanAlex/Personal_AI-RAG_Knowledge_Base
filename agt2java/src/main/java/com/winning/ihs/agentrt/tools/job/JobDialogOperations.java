package com.winning.ihs.agentrt.tools.job;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.asset.agent.Agent;
import com.winning.ihs.agentrt.asset.agent.AgentService;
import com.winning.ihs.agentrt.base.api.DialogJobSpec;
import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.base.model.JobTodo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.job.definition.JobDefRecord;
import com.winning.ihs.agentrt.job.definition.JobKey;
import com.winning.ihs.agentrt.job.schedule.JobNextFireSupport;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** dialog 任务共享逻辑 — UI REST 与 {@code job_schedule} 工具共用。 */
public final class JobDialogOperations {

    private static final ObjectMapper JSON = new ObjectMapper();

    /** 单次计划时间 — nextFireAt 消费为 0 后仍可在 UI 展示 */
    public static final String PARAM_ONCE_AT_MS = "_onceAtMs";
    /** 最近一次执行摘要 — standalone 删除终态 Todo 后仍可在 UI 展示 */
    public static final String PARAM_LAST_RUN = "_lastRun";
    /** 累计完成次数 — 与 countFinishedTodos 取较大值 */
    public static final String PARAM_RUN_COUNT = "_runCount";

    private JobDialogOperations() {}

    public static List<String> visibleScopes(String workspaceDirectory,
            Function<String, String> agentScopeResolver) {
        LinkedHashSet<String> scopes = new LinkedHashSet<>();
        if (workspaceDirectory != null && !workspaceDirectory.isBlank()) {
            scopes.add("workspace:" + Path.of(workspaceDirectory).toAbsolutePath().normalize());
        }
        if (AgentService.INSTANCE != null && agentScopeResolver != null) {
            for (Agent agent : AgentService.INSTANCE.listAgents()) {
                String scope = agentScopeResolver.apply(agent.name());
                if (scope != null && !scope.isBlank()) {
                    scopes.add(scope);
                }
            }
        }
        return new ArrayList<>(scopes);
    }

    public static JobDef buildDialogDef(DialogJobSpec spec, Function<String, String> agentScopeResolver) {
        if (spec == null || spec.getName() == null || spec.getName().isBlank()) {
            throw new IllegalArgumentException("name is required");
        }
        if (spec.getPrompt() == null || spec.getPrompt().isBlank()) {
            throw new IllegalArgumentException("prompt is required");
        }

        String agent = spec.getAgent() != null && !spec.getAgent().isBlank()
                ? spec.getAgent().trim()
                : AgentRTProp.INSTANCE.getDefaultAgent();
        String scope = agentScopeResolver != null ? agentScopeResolver.apply(agent) : JobToolSupport.workspaceScope();
        String name = spec.getName().trim();
        String jobKey = JobKey.of("dialog", scope, name).canonical();

        JobDef def = new JobDef();
        def.setJobKey(jobKey);
        def.setSource("dialog");
        def.setScope(scope);
        def.setName(name);
        def.setDisplayName(spec.getDisplayName() != null && !spec.getDisplayName().isBlank()
                ? spec.getDisplayName().trim() : name);
        def.setHandler("prompt.run");
        def.setRunMode("GLUE_PROMPT");
        def.setAgentCode(agent);
        Long onceAtMs = resolveOnceAtMs(spec);
        def.setParamsJson(buildParamsJson(agent, spec.getPrompt(), spec.getOrigin(), onceAtMs));
        applySchedule(def, spec, onceAtMs);
        def.setTriggerTz("Asia/Shanghai");
        def.setRouteStrategy("any");
        def.setMisfireStrategy(JobDefRecord.MISFIRE_IGNORE);
        def.setBlockStrategy(JobDefRecord.BLOCK_SERIAL);
        def.setTimeoutSec(3600);
        def.setMaxRetries(1);
        def.setRetryIntervalSec(60);
        boolean wantEnabled = spec.getEnabled() == null || spec.getEnabled();
        def.setEnabled(wantEnabled ? 1 : 0);
        return def;
    }

    private static Long resolveOnceAtMs(DialogJobSpec spec) {
        if (spec.getScheduleMode() != DialogJobSpec.ScheduleMode.ONCE) {
            return null;
        }
        long now = System.currentTimeMillis();
        return spec.getOnceAtMs() != null && spec.getOnceAtMs() > 0
                ? spec.getOnceAtMs() : now + 60_000;
    }

    private static void applySchedule(JobDef def, DialogJobSpec spec, Long onceAtMs) {
        long now = System.currentTimeMillis();
        DialogJobSpec.ScheduleMode mode = spec.getScheduleMode() != null
                ? spec.getScheduleMode() : DialogJobSpec.ScheduleMode.CRON;
        switch (mode) {
            case INTERVAL -> {
                def.setTriggerType("fixed_delay");
                def.setTriggerExpr(normalizeIntervalExpr(spec.getIntervalExpr()));
                def.setNextFireAt(JobNextFireSupport.initialNextFire(def, now));
            }
            case ONCE -> {
                def.setTriggerType("once");
                def.setTriggerExpr("");
                long fireAt = onceAtMs != null ? onceAtMs : now + 60_000;
                def.setNextFireAt(fireAt);
            }
            default -> {
                if (spec.getCronExpr() == null || spec.getCronExpr().isBlank()) {
                    throw new IllegalArgumentException("cronExpr is required for CRON schedule");
                }
                def.setTriggerType("cron");
                def.setTriggerExpr(spec.getCronExpr().trim());
                def.setNextFireAt(JobNextFireSupport.initialNextFire(def, now));
            }
        }
    }

    private static String normalizeIntervalExpr(String intervalExpr) {
        if (intervalExpr == null || intervalExpr.isBlank()) {
            throw new IllegalArgumentException("intervalExpr is required for INTERVAL schedule");
        }
        String trimmed = intervalExpr.trim();
        if (trimmed.startsWith("fixed_delay:") || trimmed.startsWith("fixed_rate:")) {
            return trimmed;
        }
        return "fixed_delay:" + trimmed;
    }

    private static String buildParamsJson(String agent, String prompt, String origin, Long onceAtMs) {
        try {
            LinkedHashMap<String, Object> params = new LinkedHashMap<>();
            params.put("agent", agent);
            params.put("prompt", prompt);
            if (origin != null && !origin.isBlank()) {
                params.put("_origin", origin.trim());
            }
            if (onceAtMs != null && onceAtMs > 0) {
                params.put(PARAM_ONCE_AT_MS, onceAtMs);
            }
            return JSON.writeValueAsString(params);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to serialize params: " + e.getMessage(), e);
        }
    }

    /** upsert 时保留执行历史，避免编辑任务后列表状态被清空 */
    public static void preserveExecutionHistory(JobDef next, JobDef existing) {
        if (next == null || existing == null || existing.getParamsJson() == null) {
            return;
        }
        Map<String, Object> existingParams = parseParams(existing.getParamsJson());
        Map<String, Object> nextParams = parseParams(next.getParamsJson());
        if (existingParams.containsKey(PARAM_LAST_RUN)) {
            nextParams.put(PARAM_LAST_RUN, existingParams.get(PARAM_LAST_RUN));
        }
        if (existingParams.containsKey(PARAM_RUN_COUNT)) {
            nextParams.put(PARAM_RUN_COUNT, existingParams.get(PARAM_RUN_COUNT));
        }
        next.setParamsJson(writeParams(nextParams));
    }

    /** standalone 终态 Todo 删除前写入 JobDef，供 UI 展示 lastRun / runCount */
    public static void recordExecution(JobDef def, String status, long finishedAt, String summary) {
        if (def == null) {
            return;
        }
        Map<String, Object> params = parseParams(def.getParamsJson());
        LinkedHashMap<String, Object> lastRun = new LinkedHashMap<>();
        lastRun.put("status", status);
        lastRun.put("finishedAt", finishedAt);
        if (summary != null && !summary.isBlank()) {
            lastRun.put("summary", summary);
        }
        params.put(PARAM_LAST_RUN, lastRun);
        params.put(PARAM_RUN_COUNT, intParam(params, PARAM_RUN_COUNT, 0) + 1);
        def.setParamsJson(writeParams(params));
    }

    public static Long onceAtMsFromParams(Map<String, Object> params) {
        if (params == null || params.isEmpty()) {
            return null;
        }
        Object value = params.get(PARAM_ONCE_AT_MS);
        if (value instanceof Number n && n.longValue() > 0) {
            return n.longValue();
        }
        return null;
    }

    public static int runCountFromParams(Map<String, Object> params) {
        return intParam(params, PARAM_RUN_COUNT, 0);
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> lastRunFromParams(Map<String, Object> params) {
        if (params == null || params.isEmpty()) {
            return null;
        }
        Object value = params.get(PARAM_LAST_RUN);
        if (value instanceof Map<?, ?> map && !map.isEmpty()) {
            return (Map<String, Object>) value;
        }
        return null;
    }

    private static Map<String, Object> parseParams(String paramsJson) {
        if (paramsJson == null || paramsJson.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            return new LinkedHashMap<>(JSON.readValue(paramsJson, new TypeReference<>() {}));
        } catch (Exception e) {
            return new LinkedHashMap<>();
        }
    }

    private static String writeParams(Map<String, Object> params) {
        try {
            return JSON.writeValueAsString(params);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to serialize params: " + e.getMessage(), e);
        }
    }

    private static int intParam(Map<String, Object> params, String key, int fallback) {
        if (params == null) {
            return fallback;
        }
        Object value = params.get(key);
        if (value instanceof Number n) {
            return n.intValue();
        }
        return fallback;
    }

    public static boolean isDialog(JobDef def) {
        return def != null && "dialog".equals(def.getSource());
    }

    public static List<JobDef> filterDialog(List<JobDef> defs) {
        if (defs == null || defs.isEmpty()) {
            return List.of();
        }
        return defs.stream().filter(JobDialogOperations::isDialog).toList();
    }

    public static JobTodo pickLatest(List<JobTodo> todos) {
        if (todos == null || todos.isEmpty()) {
            return null;
        }
        return todos.stream()
                .max(Comparator.comparingLong(t -> {
                    Long finished = t.getFinishedAt();
                    return finished != null && finished > 0 ? finished : t.getCreatedAt();
                }))
                .orElse(null);
    }

    public static int countFinished(List<JobTodo> todos) {
        if (todos == null || todos.isEmpty()) {
            return 0;
        }
        return (int) todos.stream().filter(t -> isTerminal(t.getStatus())).count();
    }

    private static boolean isTerminal(String status) {
        return "completed".equals(status) || "failed".equals(status)
                || "killed".equals(status) || "timeout".equals(status);
    }
}
