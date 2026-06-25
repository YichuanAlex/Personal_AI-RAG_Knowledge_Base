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
import com.winning.ihs.agentrt.tools.job.JobDialogOperations;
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

    public List<AutomationView> list(String directory) {
        requireDirectory(directory);
        JobApi api = requireJobApi();
        return api.listDialogDefs(directory).stream()
                .sorted(Comparator.comparingLong(JobDef::getUpdatedAt).reversed())
                .map(def -> toView(def, api))
                .toList();
    }

    public AutomationView detail(String jobKey, String directory) {
        requireDirectory(directory);
        JobApi api = requireJobApi();
        JobDef def = requireDialogJob(api, jobKey, directory);
        return toView(def, api);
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
        JobApi api = requireJobApi();
        if (!api.enableDef(jobKey, enabled)) {
            throw new AppException(HttpStatus.NOT_FOUND, "Job not found: " + jobKey);
        }
    }

    public void delete(String jobKey) {
        JobApi api = requireJobApi();
        if (!api.removeDef(jobKey)) {
            throw new AppException(HttpStatus.NOT_FOUND, "Job not found: " + jobKey);
        }
    }

    public String trigger(String jobKey) {
        JobApi api = requireJobApi();
        try {
            return api.trigger(jobKey);
        } catch (IllegalArgumentException e) {
            throw new AppException(HttpStatus.NOT_FOUND, e.getMessage());
        }
    }

    public List<Map<String, Object>> todos(String jobKey, Integer limit) {
        JobApi api = requireJobApi();
        int max = limit != null && limit > 0 ? Math.min(limit, 200) : 50;
        return api.listAllTodosByJobKey(jobKey).stream()
                .limit(max)
                .map(this::todoToMap)
                .toList();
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

    private JobDef requireDialogJob(JobApi api, String jobKey, String directory) {
        if (jobKey == null || jobKey.isBlank()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "jobKey is required");
        }
        JobDef def = api.getByKey(jobKey);
        if (!JobDialogOperations.isDialog(def)) {
            throw new AppException(HttpStatus.NOT_FOUND, "Job not found: " + jobKey);
        }
        boolean visible = api.listDialogDefs(directory).stream()
                .anyMatch(d -> jobKey.equals(d.getJobKey()));
        if (!visible) {
            throw new AppException(HttpStatus.NOT_FOUND, "Job not found in workspace: " + jobKey);
        }
        return def;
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
        view.setScheduleLabel(ScheduleLabelFormatter.format(def));
        view.setEnabled(def.getEnabled() == 1);
        view.setCreatedAt(def.getCreatedAt());
        view.setUpdatedAt(def.getUpdatedAt());
        view.setNextFireAt(def.getNextFireAt());
        view.setRunCount(Math.max(
                api.countFinishedTodos(def.getJobKey()),
                JobDialogOperations.runCountFromParams(params)));
        view.setOrigin(stringParam(params, "_origin", null));
        Long onceAtMs = JobDialogOperations.onceAtMsFromParams(params);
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
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", todo.getId());
        map.put("jobKey", todo.getJobKey());
        map.put("status", todo.getStatus());
        map.put("triggerMode", todo.getTriggerMode());
        map.put("fireAt", todo.getFireAt());
        map.put("createdAt", todo.getCreatedAt());
        map.put("startedAt", todo.getStartedAt());
        map.put("finishedAt", todo.getFinishedAt());
        map.put("resultSummary", todo.getResultSummary());
        map.put("errorMessage", todo.getErrorMessage());
        return map;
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
