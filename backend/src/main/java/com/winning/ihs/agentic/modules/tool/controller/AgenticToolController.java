package com.winning.ihs.agentic.modules.tool.controller;

import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.winning.ihs.agentic.common.response.ApiResponse;
import com.winning.ihs.agentic.common.response.PageResponse;
import com.winning.ihs.agentic.modules.tool.ToolService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class AgenticToolController {

    private final ToolService toolService;

    // ── Tool CRUD ──

    @PostMapping("/tools/list")
    public ApiResponse<PageResponse<Map<String, Object>>> list(@RequestBody(required = false) Map<String, Object> params) {
        if (params == null) params = Map.of();
        String keyword = params.get("keyword") != null ? (String) params.get("keyword") : null;
        Integer toolType = params.get("toolType") != null ? ((Number) params.get("toolType")).intValue() : null;
        Integer status = params.get("status") != null ? ((Number) params.get("status")).intValue() : null;
        String accessType = params.get("accessType") != null ? (String) params.get("accessType") : null;
        Boolean excludeMcp = params.get("excludeMcp") != null ? (Boolean) params.get("excludeMcp") : null;
        String scope = params.get("scope") != null ? (String) params.get("scope") : null;
        int page = params.get("page") != null ? ((Number) params.get("page")).intValue() : 1;
        int size = params.get("size") != null ? ((Number) params.get("size")).intValue() : 10;
        return ApiResponse.ok(toolService.list(keyword, toolType, status, accessType, excludeMcp, scope, page, size));
    }

    @PostMapping("/tools/detail")
    public ApiResponse<Map<String, Object>> detail(@RequestBody Map<String, Object> params) {
        Long toolId = ((Number) params.get("toolId")).longValue();
        return ApiResponse.ok(toolService.detail(toolId));
    }

    @PostMapping("/tools/create")
    public ApiResponse<Map<String, Object>> create(@RequestBody Map<String, Object> params) {
        String toolName = (String) params.get("toolName");
        String toolCode = (String) params.get("toolCode");
        String toolDesc = params.get("toolDesc") != null ? (String) params.get("toolDesc") : null;
        Integer toolType = params.get("toolType") != null ? ((Number) params.get("toolType")).intValue() : null;
        Integer accessType = params.get("accessType") != null ? ((Number) params.get("accessType")).intValue() : null;
        String iconConfig = params.get("iconConfig") != null ? (String) params.get("iconConfig") : null;
        String inputSchema = params.get("inputSchema") != null ? (String) params.get("inputSchema") : null;
        String outputSchema = params.get("outputSchema") != null ? (String) params.get("outputSchema") : null;
        String config = params.get("config") != null ? (String) params.get("config") : null;
        String resourceScope = params.get("resourceScope") != null ? (String) params.get("resourceScope") : null;
        Long ownerAppAgentId = params.get("ownerAppAgentId") != null ? ((Number) params.get("ownerAppAgentId")).longValue() : null;
        Long ownerAvatarInstanceId = params.get("ownerAvatarInstanceId") != null ? ((Number) params.get("ownerAvatarInstanceId")).longValue() : null;
        return ApiResponse.ok(toolService.create(toolName, toolCode, toolDesc, toolType, accessType, iconConfig,
                inputSchema, outputSchema, config, resourceScope, ownerAppAgentId, ownerAvatarInstanceId));
    }

    @PostMapping("/tools/update")
    public ApiResponse<Map<String, Object>> update(@RequestBody Map<String, Object> params) {
        Long toolId = ((Number) params.get("toolId")).longValue();
        return ApiResponse.ok(toolService.update(toolId, params));
    }

    @PostMapping("/tools/delete")
    public ApiResponse<Void> delete(@RequestBody Map<String, Object> params) {
        Long toolId = ((Number) params.get("toolId")).longValue();
        boolean forceUnbind = Boolean.parseBoolean(params.getOrDefault("forceUnbind", "false").toString());
        toolService.delete(toolId, forceUnbind);
        return ApiResponse.ok(null);
    }

    @PostMapping("/tools/publish")
    public ApiResponse<Map<String, Object>> publish(@RequestBody Map<String, Object> params) {
        Long toolId = ((Number) params.get("toolId")).longValue();
        return ApiResponse.ok(toolService.publish(toolId));
    }

    @PostMapping("/tools/disable")
    public ApiResponse<Map<String, Object>> disable(@RequestBody Map<String, Object> params) {
        Long toolId = ((Number) params.get("toolId")).longValue();
        return ApiResponse.ok(toolService.disable(toolId));
    }

    // ── App-Agent binding ──

    @PostMapping("/app-agent/tools/list")
    public ApiResponse<List<Map<String, Object>>> appAgentBindings(@RequestBody Map<String, Object> params) {
        Long appAgentId = ((Number) params.get("appAgentId")).longValue();
        return ApiResponse.ok(toolService.appAgentBindings(appAgentId));
    }

    @PostMapping("/app-agent/tools/bind")
    public ApiResponse<Map<String, Object>> bindToAppAgent(@RequestBody Map<String, Object> params) {
        Long appAgentId = ((Number) params.get("appAgentId")).longValue();
        Long toolId = ((Number) params.get("toolId")).longValue();
        String config = params.get("config") != null ? (String) params.get("config") : null;
        Integer priority = params.get("priority") != null ? ((Number) params.get("priority")).intValue() : null;
        Integer isRequired = params.get("isRequired") != null ? ((Number) params.get("isRequired")).intValue() : null;
        return ApiResponse.ok(toolService.bindToAppAgent(appAgentId, toolId, priority, isRequired, config));
    }

    @PostMapping("/app-agent/tools/unbind")
    public ApiResponse<Void> unbindFromAppAgent(@RequestBody Map<String, Object> params) {
        Long appAgentId = ((Number) params.get("appAgentId")).longValue();
        Long toolId = ((Number) params.get("toolId")).longValue();
        toolService.unbindFromAppAgent(appAgentId, toolId);
        return ApiResponse.ok(null);
    }

    // ── Avatar-Instance binding ──

    @PostMapping("/avatar-instance/tools/list")
    public ApiResponse<List<Map<String, Object>>> avatarBindings(@RequestBody Map<String, Object> params) {
        Long avatarInstanceId = ((Number) params.get("avatarInstanceId")).longValue();
        return ApiResponse.ok(toolService.avatarBindings(avatarInstanceId));
    }

    @PostMapping("/avatar-instance/tools/bind")
    public ApiResponse<Map<String, Object>> bindToAvatar(@RequestBody Map<String, Object> params) {
        Long avatarInstanceId = ((Number) params.get("avatarInstanceId")).longValue();
        Long toolId = ((Number) params.get("toolId")).longValue();
        String config = params.get("config") != null ? (String) params.get("config") : null;
        Integer isEnabled = params.get("isEnabled") != null ? ((Number) params.get("isEnabled")).intValue() : 1;
        return ApiResponse.ok(toolService.bindToAvatar(avatarInstanceId, toolId, isEnabled, config));
    }

    @PostMapping("/avatar-instance/tools/unbind")
    public ApiResponse<Void> unbindFromAvatar(@RequestBody Map<String, Object> params) {
        Long avatarInstanceId = ((Number) params.get("avatarInstanceId")).longValue();
        Long toolId = ((Number) params.get("toolId")).longValue();
        toolService.unbindFromAvatar(avatarInstanceId, toolId);
        return ApiResponse.ok(null);
    }

    @PostMapping("/avatar-instance/tools/toggle")
    public ApiResponse<Void> toggleAvatarBinding(@RequestBody Map<String, Object> params) {
        Long avatarInstanceId = ((Number) params.get("avatarInstanceId")).longValue();
        Long toolId = ((Number) params.get("toolId")).longValue();
        Integer isEnabled = ((Number) params.get("isEnabled")).intValue();
        toolService.toggleAvatarBinding(avatarInstanceId, toolId, isEnabled);
        return ApiResponse.ok(null);
    }
}
