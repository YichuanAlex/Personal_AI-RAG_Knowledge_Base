package com.winning.ihs.agentic.modules.appagent;

import com.winning.ihs.agentic.common.response.ApiResponse;
import com.winning.ihs.agentic.common.response.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/app-agents")
@RequiredArgsConstructor
public class AgenticAppAgentController {

    private final AppAgentService service;

    // ── CRUD ──

    @PostMapping("/list")
    public ApiResponse<PageResponse<Map<String, Object>>> list(
            @RequestBody(required = false) Map<String, Object> body) {
        if (body == null) body = Map.of();
        String keyword = (String) body.getOrDefault("keyword", null);
        Integer status = body.get("status") != null ? ((Number) body.get("status")).intValue() : null;
        String boundSystem = (String) body.getOrDefault("boundSystem", null);
        int page = body.get("page") != null ? ((Number) body.get("page")).intValue() : 1;
        int size = body.get("size") != null ? ((Number) body.get("size")).intValue() : 10;
        return ApiResponse.ok(service.list(keyword, status, boundSystem, page, size));
    }

    @PostMapping("/detail")
    public ApiResponse<Map<String, Object>> detail(@RequestBody Map<String, Object> body) {
        Long appAgentId = ((Number) body.get("appAgentId")).longValue();
        return ApiResponse.ok(service.detail(appAgentId));
    }

    @PostMapping("/create")
    public ApiResponse<Map<String, Object>> create(@RequestBody Map<String, Object> body) {
        String agentName = (String) body.get("name");
        String agentCode = (String) body.get("code");
        String agentDesc = (String) body.getOrDefault("desc", null);
        Integer agentType = body.get("type") != null ? ((Number) body.get("type")).intValue() : null;
        String promptTemplate = (String) body.getOrDefault("promptTemplate", null);
        String welcomeMessage = (String) body.getOrDefault("welcomeMessage", null);
        String boundSystemCode = (String) body.getOrDefault("boundSystemCode", null);
        String boundSystemName = (String) body.getOrDefault("boundSystemName", null);
        String boundSystemVersion = (String) body.getOrDefault("boundSystemVersion", null);
        String iconConfig = (String) body.getOrDefault("iconConfig", null);
        String config = (String) body.getOrDefault("config", null);
        String runMode = (String) body.getOrDefault("runMode", null);
        // Service signature: create(agentName, agentCode, agentDesc, agentType, promptTemplate,
        //   welcomeMessage, boundSystemCode, boundSystemName, boundSystemVersion, iconConfig, config, runMode)
        return ApiResponse.ok(service.create(agentName, agentCode, agentDesc, agentType, promptTemplate,
                welcomeMessage, boundSystemCode, boundSystemName, boundSystemVersion, iconConfig, config, runMode));
    }

    @PostMapping("/update")
    public ApiResponse<Map<String, Object>> update(@RequestBody Map<String, Object> body) {
        Long appAgentId = ((Number) body.get("appAgentId")).longValue();
        return ApiResponse.ok(service.update(appAgentId, body));
    }

    @PostMapping("/delete")
    public ApiResponse<Void> delete(@RequestBody Map<String, Object> body) {
        Long appAgentId = ((Number) body.get("appAgentId")).longValue();
        service.delete(appAgentId);
        return ApiResponse.ok("Deleted", null);
    }

    // ── Publish lifecycle ──

    @PostMapping("/validate-publish")
    public ApiResponse<Map<String, Object>> validatePublish(@RequestBody Map<String, Object> body) {
        Long appAgentId = ((Number) body.get("appAgentId")).longValue();
        String versionNo = (String) body.getOrDefault("versionNo", null);
        String versionDesc = (String) body.getOrDefault("versionDesc", null);
        String releaseNote = (String) body.getOrDefault("releaseNote", null);

        // Fetch current detail (includes bound resource counts)
        Map<String, Object> agent = service.detail(appAgentId);

        // Check bound resources
        int skillCount = agent.get("skillCount") != null ? ((Number) agent.get("skillCount")).intValue() : 0;
        int toolCount = agent.get("toolCount") != null ? ((Number) agent.get("toolCount")).intValue() : 0;
        int mcpCount = agent.get("mcpCount") != null ? ((Number) agent.get("mcpCount")).intValue() : 0;
        int a2uiCount = agent.get("a2uiCount") != null ? ((Number) agent.get("a2uiCount")).intValue() : 0;
        boolean hasBoundResources = skillCount > 0 || toolCount > 0 || mcpCount > 0 || a2uiCount > 0;

        // Check agent is in correct status for publishing
        int agentStatus = agent.get("agentStatus") != null ? ((Number) agent.get("agentStatus")).intValue() : 0;
        boolean statusValid = agentStatus == AppAgentService.DRAFT || agentStatus == AppAgentService.OFFLINE;

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("appAgentId", appAgentId);
        result.put("canPublish", statusValid && hasBoundResources);
        if (!statusValid) {
            result.put("reason", "Agent must be in DRAFT or OFFLINE status to publish, current: " + agentStatus);
        } else if (!hasBoundResources) {
            result.put("reason", "Agent has no bound resources (skills, tools, MCP services, or A2UI templates)");
        } else {
            result.put("reason", null);
        }
        result.put("versionNo", versionNo);
        result.put("versionDesc", versionDesc);
        result.put("releaseNote", releaseNote);
        result.put("skillCount", skillCount);
        result.put("toolCount", toolCount);
        result.put("mcpCount", mcpCount);
        result.put("a2uiCount", a2uiCount);
        return ApiResponse.ok(result);
    }

    @PostMapping("/publish")
    public ApiResponse<Map<String, Object>> publish(@RequestBody Map<String, Object> body) {
        Long appAgentId = ((Number) body.get("appAgentId")).longValue();
        String versionNo = (String) body.getOrDefault("versionNo", null);
        String versionDesc = (String) body.getOrDefault("versionDesc", null);
        String releaseNote = (String) body.getOrDefault("releaseNote", null);
        return ApiResponse.ok(service.publish(appAgentId, versionNo, versionDesc, releaseNote));
    }

    @PostMapping("/offline")
    public ApiResponse<Map<String, Object>> offline(@RequestBody Map<String, Object> body) {
        Long appAgentId = ((Number) body.get("appAgentId")).longValue();
        return ApiResponse.ok(service.offline(appAgentId));
    }

    // ── Bound resources ──

    @PostMapping("/bound-resources")
    public ApiResponse<Map<String, Object>> boundResources(@RequestBody Map<String, Object> body) {
        Long appAgentId = ((Number) body.get("appAgentId")).longValue();
        return ApiResponse.ok(service.boundResources(appAgentId));
    }
}
