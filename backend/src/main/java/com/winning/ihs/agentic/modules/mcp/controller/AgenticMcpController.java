package com.winning.ihs.agentic.modules.mcp.controller;

import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.winning.ihs.agentic.common.response.ApiResponse;
import com.winning.ihs.agentic.common.response.PageResponse;
import com.winning.ihs.agentic.modules.mcp.service.McpManagementService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class AgenticMcpController {

    private final McpManagementService mcpService;

    // ======================== MCP CRUD & lifecycle ========================

    @PostMapping("/mcp/list")
    public ApiResponse<PageResponse<Map<String, Object>>> list(@RequestBody(required = false) Map<String, Object> params) {
        if (params == null) params = Map.of();
        String keyword = params.get("keyword") != null ? (String) params.get("keyword") : null;
        String serviceType = params.get("serviceType") != null ? (String) params.get("serviceType") : null;
        Integer serviceStatus = params.get("serviceStatus") != null ? ((Number) params.get("serviceStatus")).intValue() : null;
        String resourceScope = params.get("resourceScope") != null ? (String) params.get("resourceScope") : null;
        int page = params.get("page") != null ? ((Number) params.get("page")).intValue() : 1;
        int size = params.get("size") != null ? ((Number) params.get("size")).intValue() : 10;
        return ApiResponse.ok(mcpService.list(keyword, serviceType, serviceStatus, resourceScope, page, size));
    }

    @PostMapping("/mcp/detail")
    public ApiResponse<Map<String, Object>> detail(@RequestBody Map<String, Object> params) {
        Long mcpServiceId = ((Number) params.get("mcpServiceId")).longValue();
        return ApiResponse.ok(mcpService.getById(mcpServiceId));
    }

    @PostMapping("/mcp/create")
    public ApiResponse<Map<String, Object>> create(@RequestBody Map<String, Object> params) {
        String serviceName = (String) params.get("serviceName");
        String serviceCode = (String) params.get("serviceCode");
        String serviceDesc = params.get("serviceDesc") != null ? (String) params.get("serviceDesc") : null;
        Integer serviceType = params.get("serviceType") != null ? ((Number) params.get("serviceType")).intValue() : 2;
        String endpointUrl = params.get("endpointUrl") != null ? (String) params.get("endpointUrl") : null;
        Integer authType = params.get("authType") != null ? ((Number) params.get("authType")).intValue() : 1;
        String authConfig = params.get("authConfig") != null ? params.get("authConfig").toString() : null;
        String config = params.get("config") != null ? params.get("config").toString() : null;
        String syncConfig = params.get("syncConfig") != null ? params.get("syncConfig").toString() : null;
        String resourceScope = params.get("resourceScope") != null ? (String) params.get("resourceScope") : null;
        Long ownerAppAgentId = params.get("ownerAppAgentId") != null ? ((Number) params.get("ownerAppAgentId")).longValue() : null;
        Long ownerAvatarInstanceId = params.get("ownerAvatarInstanceId") != null ? ((Number) params.get("ownerAvatarInstanceId")).longValue() : null;
        return ApiResponse.ok(mcpService.create(serviceName, serviceCode, serviceDesc, serviceType, endpointUrl,
                authType, authConfig, config, syncConfig, resourceScope, ownerAppAgentId, ownerAvatarInstanceId));
    }

    @PostMapping("/mcp/update")
    public ApiResponse<Map<String, Object>> update(@RequestBody Map<String, Object> params) {
        Long mcpServiceId = ((Number) params.get("mcpServiceId")).longValue();
        return ApiResponse.ok(mcpService.update(mcpServiceId, params));
    }

    @PostMapping("/mcp/delete")
    public ApiResponse<Void> delete(@RequestBody Map<String, Object> params) {
        Long mcpServiceId = ((Number) params.get("mcpServiceId")).longValue();
        boolean forceUnbind = Boolean.parseBoolean(params.getOrDefault("forceUnbind", "false").toString());
        mcpService.delete(mcpServiceId, forceUnbind);
        return ApiResponse.ok(null);
    }

    @PostMapping("/mcp/publish")
    public ApiResponse<Map<String, Object>> publish(@RequestBody Map<String, Object> params) {
        Long mcpServiceId = ((Number) params.get("mcpServiceId")).longValue();
        return ApiResponse.ok(mcpService.publish(mcpServiceId));
    }

    @PostMapping("/mcp/disable")
    public ApiResponse<Map<String, Object>> disable(@RequestBody Map<String, Object> params) {
        Long mcpServiceId = ((Number) params.get("mcpServiceId")).longValue();
        return ApiResponse.ok(mcpService.disable(mcpServiceId));
    }

    @PostMapping("/mcp/connect")
    public ApiResponse<Map<String, Object>> connect(@RequestBody Map<String, Object> params) {
        Long mcpServiceId = ((Number) params.get("mcpServiceId")).longValue();
        return ApiResponse.ok(mcpService.connect(mcpServiceId));
    }

    @PostMapping("/mcp/disconnect")
    public ApiResponse<Map<String, Object>> disconnect(@RequestBody Map<String, Object> params) {
        Long mcpServiceId = ((Number) params.get("mcpServiceId")).longValue();
        return ApiResponse.ok(mcpService.disconnect(mcpServiceId));
    }

    @PostMapping("/mcp/restart")
    public ApiResponse<Map<String, Object>> restart(@RequestBody Map<String, Object> params) {
        Long mcpServiceId = ((Number) params.get("mcpServiceId")).longValue();
        return ApiResponse.ok(mcpService.restart(mcpServiceId));
    }

    @PostMapping("/mcp/sync-tools")
    public ApiResponse<Map<String, Object>> syncTools(@RequestBody Map<String, Object> params) {
        Long mcpServiceId = ((Number) params.get("mcpServiceId")).longValue();
        return ApiResponse.ok(mcpService.syncTools(mcpServiceId));
    }

    // ======================== App-Agent binding ========================

    @PostMapping("/app-agent/mcp/list")
    public ApiResponse<List<Map<String, Object>>> appAgentBindings(@RequestBody Map<String, Object> params) {
        String appAgentId = (String) params.get("appAgentId");
        return ApiResponse.ok(mcpService.listAppAgentBindings(appAgentId));
    }

    @PostMapping("/app-agent/mcp/bind")
    public ApiResponse<Map<String, Object>> bindToAppAgent(@RequestBody Map<String, Object> params) {
        String appAgentId = (String) params.get("appAgentId");
        Long mcpServiceId = ((Number) params.get("mcpServiceId")).longValue();
        String config = params.get("config") != null ? params.get("config").toString() : null;
        return ApiResponse.ok(mcpService.bindToAppAgent(appAgentId, mcpServiceId, config));
    }

    @PostMapping("/app-agent/mcp/unbind")
    public ApiResponse<Void> unbindFromAppAgent(@RequestBody Map<String, Object> params) {
        String appAgentId = (String) params.get("appAgentId");
        Long mcpServiceId = ((Number) params.get("mcpServiceId")).longValue();
        mcpService.unbindFromAppAgent(appAgentId, mcpServiceId);
        return ApiResponse.ok(null);
    }

    // ======================== Avatar-Instance binding ========================

    @PostMapping("/avatar-instance/mcp/list")
    public ApiResponse<List<Map<String, Object>>> avatarBindings(@RequestBody Map<String, Object> params) {
        String avatarInstanceId = (String) params.get("avatarInstanceId");
        return ApiResponse.ok(mcpService.listAvatarBindings(avatarInstanceId));
    }

    @PostMapping("/avatar-instance/mcp/bind")
    public ApiResponse<Map<String, Object>> bindToAvatar(@RequestBody Map<String, Object> params) {
        String avatarInstanceId = (String) params.get("avatarInstanceId");
        Long mcpServiceId = ((Number) params.get("mcpServiceId")).longValue();
        Integer isEnabled = params.get("isEnabled") != null ? ((Number) params.get("isEnabled")).intValue() : 1;
        String config = params.get("config") != null ? params.get("config").toString() : null;
        return ApiResponse.ok(mcpService.bindToAvatar(avatarInstanceId, mcpServiceId, isEnabled, config));
    }

    @PostMapping("/avatar-instance/mcp/unbind")
    public ApiResponse<Void> unbindFromAvatar(@RequestBody Map<String, Object> params) {
        String avatarInstanceId = (String) params.get("avatarInstanceId");
        Long mcpServiceId = ((Number) params.get("mcpServiceId")).longValue();
        mcpService.unbindFromAvatar(avatarInstanceId, mcpServiceId);
        return ApiResponse.ok(null);
    }

    @PostMapping("/avatar-instance/mcp/toggle")
    public ApiResponse<Void> toggleAvatarBinding(@RequestBody Map<String, Object> params) {
        String avatarInstanceId = (String) params.get("avatarInstanceId");
        Long mcpServiceId = ((Number) params.get("mcpServiceId")).longValue();
        Integer isEnabled = ((Number) params.get("isEnabled")).intValue();
        mcpService.toggleAvatarBinding(avatarInstanceId, mcpServiceId, isEnabled);
        return ApiResponse.ok(null);
    }
}
