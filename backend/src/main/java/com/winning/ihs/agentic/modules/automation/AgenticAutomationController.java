package com.winning.ihs.agentic.modules.automation;

import com.winning.ihs.agentic.common.response.ApiResponse;
import com.winning.ihs.agentic.modules.automation.dto.*;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/automations")
@RequiredArgsConstructor
public class AgenticAutomationController {

    private final AutomationService automationService;

    @PostMapping("/list")
    public ApiResponse<List<AutomationView>> list(@RequestBody AutomationListRequest req) {
        return ApiResponse.ok(automationService.list(req.getDirectory()));
    }

    @PostMapping("/detail")
    public ApiResponse<AutomationView> detail(@RequestBody AutomationDetailRequest req) {
        return ApiResponse.ok(automationService.detail(req.getJobKey(), req.getDirectory()));
    }

    @PostMapping("/upsert")
    public ApiResponse<AutomationView> upsert(@RequestBody AutomationUpsertRequest req) {
        return ApiResponse.ok(automationService.upsert(req));
    }

    @PostMapping("/update-yaml")
    public ApiResponse<AutomationView> updateYaml(@RequestBody AutomationYamlUpdateRequest req) {
        return ApiResponse.ok(automationService.updateYaml(req));
    }

    @PostMapping("/enable")
    public ApiResponse<Void> enable(@RequestBody AutomationEnableRequest req) {
        automationService.enable(req.getJobKey(), req.isEnabled());
        return ApiResponse.ok(null);
    }

    @PostMapping("/delete")
    public ApiResponse<Void> delete(@RequestBody AutomationDeleteRequest req) {
        automationService.delete(req.getJobKey());
        return ApiResponse.ok(null);
    }

    @PostMapping("/trigger")
    public ApiResponse<Map<String, String>> trigger(@RequestBody AutomationTriggerRequest req) {
        String todoId = automationService.trigger(req.getJobKey());
        return ApiResponse.ok(Map.of("todoId", todoId));
    }

    @PostMapping("/todos")
    public ApiResponse<List<Map<String, Object>>> todos(@RequestBody AutomationTodosRequest req) {
        return ApiResponse.ok(automationService.todos(req.getJobKey(), req.getLimit()));
    }

    @PostMapping("/runs")
    public ApiResponse<List<AutomationRunView>> runs(@RequestBody AutomationRunsRequest req) {
        return ApiResponse.ok(automationService.listRuns(req.getJobKey(), req.getLimit()));
    }
}
