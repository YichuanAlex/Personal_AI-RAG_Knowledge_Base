package com.winning.ihs.agentic.modules.automation;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentic.common.exception.AppException;
import com.winning.ihs.agentic.modules.automation.dto.*;
import com.winning.ihs.agentrt.base.api.DialogJobSpec;
import com.winning.ihs.agentrt.base.api.JobApi;
import com.winning.ihs.agentrt.base.api.JobApiHolder;
import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.base.model.JobTodo;
import com.winning.ihs.agentic.modules.dgspace.DgspaceLocalJobService;
import com.winning.ihs.agentrt.tools.job.JobDialogOperations;
import com.winning.ihs.agentrt.job.execute.HeadlessPromptRunner;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class AutomationService {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final DgspaceLocalJobService localJobService;

    public List<AutomationView> list(String directory) {
        JobApi api = optionalJobApi();
        return localJobService.listAll().stream()
                .map(item -> toViewFromYaml(item, api))
                .toList();
    }

    public AutomationView detail(String jobKey, String directory) {
        DgspaceLocalJobService.LocalJobItem item = localJobService.requireByJobKey(jobKey);
        return toViewFromYaml(item, optionalJobApi());
    }

    public AutomationView upsert(AutomationUpsertRequest req) {
        requireDirectory(req.getDirectory());
        if (req.getName() == null || req.getName().isBlank()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "name is required");
        }
        if (req.getPrompt() == null || req.getPrompt().isBlank()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "prompt is required");
        }
        JobApi api = requireJobApi();
        DialogJobSpec spec = toSpec(req);
        spec.setOrigin("ui");
        JobDef def = api.upsertDialogSchedule(spec);
        return toView(def, api);
    }

    public void enable(String jobKey, boolean enabled) {
        try {
            localJobService.setEnabled(jobKey, enabled);
        } catch (IllegalArgumentException e) {
            throw new AppException(HttpStatus.NOT_FOUND, e.getMessage());
        } catch (Exception e) {
            throw new AppException(HttpStatus.INTERNAL_SERVER_ERROR, "更新任务状态失败: " + e.getMessage());
        }
    }

    public void delete(String jobKey) {
        try {
            localJobService.deleteByJobKey(jobKey);
        } catch (IllegalArgumentException e) {
            throw new AppException(HttpStatus.NOT_FOUND, e.getMessage());
        } catch (Exception e) {
            throw new AppException(HttpStatus.INTERNAL_SERVER_ERROR, "删除任务失败: " + e.getMessage());
        }
    }

    public AutomationView updateYaml(AutomationYamlUpdateRequest req) {
        requireJobKey(req.getJobKey());
        if (req.getDisplayName() == null || req.getDisplayName().isBlank()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "displayName is required");
        }
        if (req.getPrompt() == null || req.getPrompt().isBlank()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "prompt is required");
        }
        localJobService.requireByJobKey(req.getJobKey());
        try {
            localJobService.updateContent(req.getJobKey(), new DgspaceLocalJobService.YamlJobUpdate(
                    req.getDisplayName().trim(),
                    req.getPrompt().trim(),
                    req.getScheduleMode(),
                    req.getCronExpr(),
                    req.getIntervalExpr(),
                    req.getOnceAtMs(),
                    req.getEnabled()));
        } catch (IllegalArgumentException e) {
            throw new AppException(HttpStatus.NOT_FOUND, e.getMessage());
        } catch (Exception e) {
            throw new AppException(HttpStatus.INTERNAL_SERVER_ERROR, "更新任务失败: " + e.getMessage());
        }
        return detail(req.getJobKey(), null);
    }

    public String trigger(String jobKey) {
        localJobService.requireByJobKey(jobKey);
        JobApi api = requireJobApi();
        try {
            return api.trigger(jobKey);
        } catch (IllegalArgumentException e) {
            throw new AppException(HttpStatus.NOT_FOUND, e.getMessage());
        }
    }

    public List<Map<String, Object>> todos(String jobKey, Integer limit) {
        return listRuns(jobKey, limit).stream()
                .map(this::runToLegacyMap)
                .toList();
    }

    public List<AutomationRunView> listRuns(String jobKey, Integer limit) {
        requireJobKey(jobKey);
        localJobService.requireByJobKey(jobKey);
        JobApi api = requireJobApi();
        JobDef def = api.getByKey(jobKey);
        int max = limit != null && limit > 0 ? Math.min(limit, 200) : 50;
        Map<String, AutomationRunView> merged = new LinkedHashMap<>();

        if (def != null) {
            Map<String, Object> params = parseParams(def.getParamsJson());
            for (Map<String, Object> entry : JobDialogOperations.runHistoryFromParams(params)) {
                AutomationRunView view = runFromHistory(entry);
                if (view.getTodoId() != null) {
                    merged.put(view.getTodoId(), view);
                }
            }
            if (merged.isEmpty()) {
                Map<String, Object> lastRun = JobDialogOperations.lastRunFromParams(params);
                if (lastRun != null && !lastRun.isEmpty()) {
                    merged.put("legacy", legacyRunFromLastRun(lastRun));
                }
            }
        }

        for (JobTodo todo : api.listAllTodosByJobKey(jobKey)) {
            merged.put(todo.getId(), runFromTodo(todo));
        }

        return merged.values().stream()
                .sorted(Comparator.comparingLong(this::runSortKey).reversed())
                .limit(max)
                .toList();
    }

    private JobApi optionalJobApi() {
        return JobApiHolder.INSTANCE;
    }

    private JobApi requireJobApi() {
        JobApi api = JobApiHolder.INSTANCE;
        if (api == null) {
            throw new AppException(HttpStatus.SERVICE_UNAVAILABLE, "Job scheduling is not enabled");
        }
        return api;
    }

    private static void requireDirectory(String directory) {
        if (directory == null || directory.isBlank()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "directory is required");
        }
    }

    private static void requireJobKey(String jobKey) {
        if (jobKey == null || jobKey.isBlank()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "jobKey is required");
        }
    }

    private AutomationView toViewFromYaml(DgspaceLocalJobService.LocalJobItem item, JobApi api) {
        JobDef scheduleDef = new JobDef();
        scheduleDef.setTriggerType(item.triggerType());
        scheduleDef.setTriggerExpr(item.triggerExpr());

        AutomationView view = new AutomationView();
        view.setJobKey(item.jobKey());
        view.setName(item.name());
        view.setDisplayName(item.displayName() != null ? item.displayName() : item.name());
        view.setAgent(item.agent());
        view.setPrompt(item.prompt());
        view.setScope(item.scope());
        view.setScopeLabel(item.scopeLabel());
        view.setWorkspaceDirectory(item.workspaceDirectory());
        view.setYamlPath(item.yamlRelativePath());
        view.setTriggerType(item.triggerType());
        view.setTriggerExpr(item.triggerExpr());
        view.setScheduleLabel(ScheduleLabelFormatter.format(scheduleDef));
        view.setEnabled(item.enabled());
        view.setCreatedAt(item.updatedAt());
        view.setUpdatedAt(item.updatedAt());
        view.setOrigin("yaml");

        if (api != null) {
            JobDef runtime = api.getByKey(item.jobKey());
            if (runtime != null) {
                Map<String, Object> params = parseParams(runtime.getParamsJson());
                String workspace = stringParam(params, "workspace", null);
                if (workspace != null && !workspace.isBlank()) {
                    view.setWorkspaceDirectory(workspace.trim());
                }
                view.setEnabled(runtime.getEnabled() == 1);
                view.setNextFireAt(runtime.getNextFireAt());
                view.setRunCount(Math.max(api.countFinishedTodos(item.jobKey()), 0));
                JobTodo latest = api.findLatestTodo(item.jobKey());
                if (latest != null) {
                    Long finishedAt = latest.getFinishedAt();
                    view.setLastRun(toLastRunView(
                            latest.getStatus(),
                            finishedAt != null ? finishedAt : 0L,
                            latest.getResultSummary()));
                } else {
                    Map<String, Object> storedLastRun = JobDialogOperations.lastRunFromParams(params);
                    if (storedLastRun != null) {
                        view.setLastRun(toLastRunView(
                                stringParam(storedLastRun, "status", null),
                                longParam(storedLastRun, "finishedAt", 0),
                                stringParam(storedLastRun, "summary", null)));
                    }
                    view.setRunCount(Math.max(
                            view.getRunCount(),
                            JobDialogOperations.runCountFromParams(params)));
                }
            }
        }
        return view;
    }

    private AutomationView toView(JobDef def, JobApi api) {
        Map<String, Object> params = parseParams(def.getParamsJson());
        AutomationView view = new AutomationView();
        view.setJobKey(def.getJobKey());
        view.setName(def.getName());
        view.setDisplayName(def.getDisplayName() != null ? def.getDisplayName() : def.getName());
        view.setAgent(stringParam(params, "agent", def.getAgentCode()));
        view.setPrompt(stringParam(params, "prompt", ""));
        view.setScope(def.getScope());
        String workspace = stringParam(params, "workspace", null);
        if (workspace != null && !workspace.isBlank()) {
            view.setWorkspaceDirectory(workspace.trim());
        }
        view.setTriggerType(def.getTriggerType());
        view.setTriggerExpr(def.getTriggerExpr());
        Map<String, Object> scheduleUi = JobDialogOperations.scheduleUiFromParams(params);
        Long onceAtMs = JobDialogOperations.onceAtMsFromParams(params);
        if (scheduleUi != null) {
            view.setScheduleUi(scheduleUi);
            view.setScheduleLabel(ScheduleLabelFormatter.formatFromUi(scheduleUi, onceAtMs));
        } else {
            view.setScheduleLabel(ScheduleLabelFormatter.format(def));
        }
        view.setEnabled(def.getEnabled() == 1);
        view.setCreatedAt(def.getCreatedAt());
        view.setUpdatedAt(def.getUpdatedAt());
        view.setNextFireAt(def.getNextFireAt());
        view.setRunCount(Math.max(
                api.countFinishedTodos(def.getJobKey()),
                JobDialogOperations.runCountFromParams(params)));
        view.setOrigin(stringParam(params, "_origin", null));
        if (onceAtMs != null) {
            view.setOnceAtMs(onceAtMs);
        }
        JobTodo latest = api.findLatestTodo(def.getJobKey());
        if (latest != null) {
            Long finishedAt = latest.getFinishedAt();
            view.setLastRun(toLastRunView(
                    latest.getStatus(),
                    finishedAt != null ? finishedAt : 0L,
                    latest.getResultSummary()));
        } else {
            Map<String, Object> storedLastRun = JobDialogOperations.lastRunFromParams(params);
            if (storedLastRun != null) {
                view.setLastRun(toLastRunView(
                        stringParam(storedLastRun, "status", null),
                        longParam(storedLastRun, "finishedAt", 0),
                        stringParam(storedLastRun, "summary", null)));
            }
        }
        return view;
    }

    private static LastRunView toLastRunView(String status, long finishedAt, String summary) {
        LastRunView lastRun = new LastRunView();
        lastRun.setStatus(status);
        if (finishedAt > 0) {
            lastRun.setFinishedAt(finishedAt);
        }
        lastRun.setSummary(summary);
        return lastRun;
    }

    private static long longParam(Map<String, Object> params, String key, long fallback) {
        Object value = params.get(key);
        if (value instanceof Number n) {
            return n.longValue();
        }
        return fallback;
    }

    private Map<String, Object> todoToMap(JobTodo todo) {
        return runToLegacyMap(runFromTodo(todo));
    }

    private AutomationRunView runFromTodo(JobTodo todo) {
        AutomationRunView view = new AutomationRunView();
        view.setTodoId(todo.getId());
        view.setSessionId(HeadlessPromptRunner.jobSessionId(todo.getId()));
        view.setStatus(todo.getStatus());
        view.setTriggerMode(todo.getTriggerMode());
        view.setFireAt(todo.getFireAt());
        view.setStartedAt(todo.getStartedAt());
        view.setFinishedAt(todo.getFinishedAt());
        view.setSummary(todo.getResultSummary());
        view.setErrorMessage(todo.getErrorMessage());
        return view;
    }

    private AutomationRunView legacyRunFromLastRun(Map<String, Object> lastRun) {
        AutomationRunView view = new AutomationRunView();
        view.setTodoId("legacy");
        view.setStatus(stringParam(lastRun, "status", null));
        view.setFinishedAt(longObjParam(lastRun, "finishedAt"));
        view.setStartedAt(longObjParam(lastRun, "startedAt"));
        view.setSummary(stringParam(lastRun, "summary", null));
        return view;
    }

    private AutomationRunView runFromHistory(Map<String, Object> entry) {
        AutomationRunView view = new AutomationRunView();
        view.setTodoId(stringParam(entry, "todoId", null));
        view.setSessionId(stringParam(entry, "sessionId", null));
        if (view.getSessionId() == null && view.getTodoId() != null) {
            view.setSessionId(HeadlessPromptRunner.jobSessionId(view.getTodoId()));
        }
        view.setStatus(stringParam(entry, "status", null));
        view.setTriggerMode(stringParam(entry, "triggerMode", null));
        view.setFireAt(longObjParam(entry, "fireAt"));
        view.setStartedAt(longObjParam(entry, "startedAt"));
        view.setFinishedAt(longObjParam(entry, "finishedAt"));
        view.setSummary(stringParam(entry, "summary", null));
        view.setErrorMessage(stringParam(entry, "errorMessage", null));
        return view;
    }

    private Map<String, Object> runToLegacyMap(AutomationRunView view) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", view.getTodoId());
        map.put("todoId", view.getTodoId());
        map.put("sessionId", view.getSessionId());
        map.put("status", view.getStatus());
        map.put("triggerMode", view.getTriggerMode());
        map.put("fireAt", view.getFireAt());
        map.put("startedAt", view.getStartedAt());
        map.put("finishedAt", view.getFinishedAt());
        map.put("resultSummary", view.getSummary());
        map.put("errorMessage", view.getErrorMessage());
        return map;
    }

    private long runSortKey(AutomationRunView view) {
        if (view.getStartedAt() != null && view.getStartedAt() > 0) {
            return view.getStartedAt();
        }
        if (view.getFireAt() != null && view.getFireAt() > 0) {
            return view.getFireAt();
        }
        if (view.getFinishedAt() != null && view.getFinishedAt() > 0) {
            return view.getFinishedAt();
        }
        return 0L;
    }

    private static Long longObjParam(Map<String, Object> params, String key) {
        Object value = params.get(key);
        if (value instanceof Number n) {
            return n.longValue();
        }
        return null;
    }

    private static DialogJobSpec toSpec(AutomationUpsertRequest req) {
        DialogJobSpec spec = new DialogJobSpec();
        spec.setName(req.getName().trim());
        spec.setDisplayName(req.getDisplayName() != null && !req.getDisplayName().isBlank()
                ? req.getDisplayName().trim() : req.getName().trim());
        spec.setAgent(req.getAgent());
        spec.setPrompt(req.getPrompt());
        spec.setWorkspaceDirectory(req.getDirectory());
        spec.setScheduleMode(parseScheduleMode(req.getScheduleMode()));
        spec.setCronExpr(req.getCronExpr());
        spec.setIntervalExpr(req.getIntervalExpr());
        spec.setOnceAtMs(req.getOnceAtMs());
        spec.setEnabled(req.getEnabled() == null || req.getEnabled());
        spec.setScheduleUi(req.getScheduleUi());
        return spec;
    }

    private static DialogJobSpec.ScheduleMode parseScheduleMode(String mode) {
        if (mode == null || mode.isBlank()) {
            return DialogJobSpec.ScheduleMode.CRON;
        }
        return switch (mode.trim().toUpperCase()) {
            case "INTERVAL" -> DialogJobSpec.ScheduleMode.INTERVAL;
            case "ONCE" -> DialogJobSpec.ScheduleMode.ONCE;
            default -> DialogJobSpec.ScheduleMode.CRON;
        };
    }

    private static Map<String, Object> parseParams(String paramsJson) {
        if (paramsJson == null || paramsJson.isBlank()) {
            return Map.of();
        }
        try {
            return JSON.readValue(paramsJson, new TypeReference<>() {});
        } catch (Exception e) {
            return Map.of();
        }
    }

    private static String stringParam(Map<String, Object> params, String key, String fallback) {
        Object value = params.get(key);
        if (value instanceof String s && !s.isBlank()) {
            return s;
        }
        return fallback;
    }
}
