package com.winning.ihs.agentic.modules.a2ui.controller;

import com.winning.ihs.agentic.common.response.ApiResponse;
import com.winning.ihs.agentic.common.response.PageResponse;
import com.winning.ihs.agentic.modules.a2ui.service.A2uiService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/a2ui-templates")
@RequiredArgsConstructor
public class AgenticA2uiController {

    private final A2uiService a2uiService;

    // ---- Template CRUD ----

    @PostMapping("/list")
    public ApiResponse<PageResponse<Map<String, Object>>> list(@RequestBody(required = false) Map<String, Object> params) {
        if (params == null) params = Map.of();
        String keyword = params.get("keyword") != null ? (String) params.get("keyword") : null;
        Integer templateStatus = params.get("templateStatus") != null ? ((Number) params.get("templateStatus")).intValue() : null;
        Integer riskLevel = params.get("riskLevel") != null ? ((Number) params.get("riskLevel")).intValue() : null;
        String visibilityScope = params.get("visibilityScope") != null ? (String) params.get("visibilityScope") : null;
        String resourceScope = params.get("resourceScope") != null ? (String) params.get("resourceScope") : null;
        String category = params.get("category") != null ? (String) params.get("category") : null;
        int page = params.get("page") != null ? ((Number) params.get("page")).intValue() : 1;
        int size = params.get("size") != null ? ((Number) params.get("size")).intValue() : 10;
        return ApiResponse.ok(a2uiService.list(keyword, templateStatus, riskLevel, visibilityScope, resourceScope, category, page, size));
    }

    @PostMapping("/detail")
    public ApiResponse<Map<String, Object>> getById(@RequestBody Map<String, Object> params) {
        Integer templateId = ((Number) params.get("templateId")).intValue();
        return ApiResponse.ok(a2uiService.getById(templateId));
    }

    @PostMapping("/create")
    public ApiResponse<Map<String, Object>> create(@RequestBody Map<String, Object> params) {
        String name = (String) params.get("templateName");
        String desc = params.get("templateDesc") != null ? (String) params.get("templateDesc") : null;
        String surfaceId = params.get("surfaceId") != null ? (String) params.get("surfaceId") : null;
        String category = params.get("category") != null ? (String) params.get("category") : null;
        String tags = params.get("tags") != null ? (String) params.get("tags") : null;
        String scenarios = params.get("scenarios") != null ? (String) params.get("scenarios") : null;
        Integer riskLevel = params.get("riskLevel") != null ? ((Number) params.get("riskLevel")).intValue() : null;
        String visibilityScopes = params.get("visibilityScopes") != null ? (String) params.get("visibilityScopes") : null;
        String iconConfig = params.get("iconConfig") != null ? (String) params.get("iconConfig") : null;
        Integer sortOrder = params.get("sortOrder") != null ? ((Number) params.get("sortOrder")).intValue() : null;
        String resourceScope = params.get("resourceScope") != null ? (String) params.get("resourceScope") : null;
        String ownerAppAgentId = params.get("ownerAppAgentId") != null ? (String) params.get("ownerAppAgentId") : null;
        String ownerAvatarInstanceId = params.get("ownerAvatarInstanceId") != null ? (String) params.get("ownerAvatarInstanceId") : null;
        return ApiResponse.ok(a2uiService.create(name, desc, surfaceId, category, tags, scenarios, riskLevel, visibilityScopes, iconConfig, sortOrder, resourceScope, ownerAppAgentId, ownerAvatarInstanceId));
    }

    @PostMapping("/update")
    public ApiResponse<Map<String, Object>> update(@RequestBody Map<String, Object> params) {
        Integer templateId = ((Number) params.get("templateId")).intValue();
        return ApiResponse.ok(a2uiService.update(templateId, params));
    }

    @PostMapping("/enable")
    public ApiResponse<Map<String, Object>> enable(@RequestBody Map<String, Object> params) {
        Integer templateId = ((Number) params.get("templateId")).intValue();
        return ApiResponse.ok(a2uiService.enable(templateId));
    }

    @PostMapping("/disable")
    public ApiResponse<Map<String, Object>> disable(@RequestBody Map<String, Object> params) {
        Integer templateId = ((Number) params.get("templateId")).intValue();
        return ApiResponse.ok(a2uiService.disable(templateId));
    }

    @PostMapping("/delete")
    public ApiResponse<Void> delete(@RequestBody Map<String, Object> params) {
        Integer templateId = ((Number) params.get("templateId")).intValue();
        boolean forceUnbind = params.get("forceUnbind") != null && Boolean.parseBoolean(params.get("forceUnbind").toString());
        a2uiService.delete(templateId, forceUnbind);
        return ApiResponse.ok(null);
    }

    @PostMapping("/promote-version")
    public ApiResponse<Map<String, Object>> promoteVersion(@RequestBody Map<String, Object> params) {
        Integer templateId = ((Number) params.get("templateId")).intValue();
        Integer versionId = ((Number) params.get("versionId")).intValue();
        return ApiResponse.ok(a2uiService.promoteVersion(templateId, versionId));
    }

    // ---- App-agent binding ----

    @PostMapping("/app-agents/a2ui/list")
    public ApiResponse<List<Map<String, Object>>> listAppAgentA2uiTemplates(@RequestBody Map<String, Object> params) {
        String appAgentId = (String) params.get("appAgentId");
        return ApiResponse.ok(a2uiService.listAppAgentA2uiTemplates(appAgentId));
    }

    @PostMapping("/app-agents/a2ui/bind")
    public ApiResponse<Map<String, Object>> bindAppAgent(@RequestBody Map<String, Object> params) {
        String appAgentId = (String) params.get("appAgentId");
        Integer templateId = ((Number) params.get("templateId")).intValue();
        String config = params.get("config") != null ? (String) params.get("config") : null;
        return ApiResponse.ok(a2uiService.bindAppAgent(appAgentId, templateId, config));
    }

    @PostMapping("/app-agents/a2ui/unbind")
    public ApiResponse<Void> unbindAppAgent(@RequestBody Map<String, Object> params) {
        String appAgentId = (String) params.get("appAgentId");
        Integer templateId = ((Number) params.get("templateId")).intValue();
        a2uiService.unbindAppAgent(appAgentId, templateId);
        return ApiResponse.ok(null);
    }

    // ---- Avatar instance binding ----

    @PostMapping("/avatar-instance/a2ui/list")
    public ApiResponse<List<Map<String, Object>>> listAvatarInstanceA2uiTemplates(@RequestBody Map<String, Object> params) {
        String avatarInstanceId = (String) params.get("avatarInstanceId");
        return ApiResponse.ok(a2uiService.listAvatarInstanceA2uiTemplates(avatarInstanceId));
    }

    @PostMapping("/avatar-instance/a2ui/bind")
    public ApiResponse<Map<String, Object>> bindAvatarInstance(@RequestBody Map<String, Object> params) {
        String avatarInstanceId = (String) params.get("avatarInstanceId");
        Integer templateId = ((Number) params.get("templateId")).intValue();
        Integer versionId = params.get("versionId") != null ? ((Number) params.get("versionId")).intValue() : null;
        String config = params.get("config") != null ? (String) params.get("config") : null;
        return ApiResponse.ok(a2uiService.bindAvatarInstance(avatarInstanceId, templateId, versionId, config));
    }

    @PostMapping("/avatar-instance/a2ui/unbind")
    public ApiResponse<Void> unbindAvatarInstance(@RequestBody Map<String, Object> params) {
        String avatarInstanceId = (String) params.get("avatarInstanceId");
        Integer templateId = ((Number) params.get("templateId")).intValue();
        a2uiService.unbindAvatarInstance(avatarInstanceId, templateId);
        return ApiResponse.ok(null);
    }

    @PostMapping("/avatar-instance/a2ui/toggle")
    public ApiResponse<Void> toggleAvatarBinding(@RequestBody Map<String, Object> params) {
        String avatarInstanceId = (String) params.get("avatarInstanceId");
        Integer templateId = ((Number) params.get("templateId")).intValue();
        Integer isEnabled = ((Number) params.get("isEnabled")).intValue();
        a2uiService.toggleAvatarBinding(avatarInstanceId, templateId, isEnabled);
        return ApiResponse.ok(null);
    }
}
