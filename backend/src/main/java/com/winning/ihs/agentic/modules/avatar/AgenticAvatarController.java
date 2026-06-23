package com.winning.ihs.agentic.modules.avatar;

import com.winning.ihs.agentic.common.response.ApiResponse;
import com.winning.ihs.agentic.common.response.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/avatar-instances")
@RequiredArgsConstructor
public class AgenticAvatarController {

    private final AvatarService avatarService;

    // ── CRUD ──

    @PostMapping("/list")
    public ApiResponse<PageResponse<Map<String, Object>>> list(
            @RequestBody(required = false) Map<String, Object> body) {
        if (body == null) body = Map.of();
        String keyword = (String) body.getOrDefault("keyword", null);
        Integer instanceStatus = body.get("instanceStatus") != null
                ? ((Number) body.get("instanceStatus")).intValue() : null;
        int page = body.get("page") != null ? ((Number) body.get("page")).intValue() : 1;
        int size = body.get("size") != null ? ((Number) body.get("size")).intValue() : 20;
        return ApiResponse.ok(avatarService.list(keyword, instanceStatus, page, size));
    }

    @PostMapping("/detail")
    public ApiResponse<Map<String, Object>> detail(@RequestBody Map<String, Object> body) {
        Long avatarInstanceId = ((Number) body.get("avatarInstanceId")).longValue();
        return ApiResponse.ok(avatarService.detail(avatarInstanceId));
    }

    @PostMapping("/create")
    public ApiResponse<Map<String, Object>> create(@RequestBody Map<String, Object> body) {
        String instanceName = (String) body.get("instanceName");
        String avatarCode = (String) body.get("avatarCode");
        String instanceDesc = (String) body.getOrDefault("instanceDesc", null);
        String systemPrompt = (String) body.getOrDefault("systemPrompt", null);
        String modelId = (String) body.getOrDefault("modelId", null);
        Integer maxTokens = body.get("maxTokens") != null ? ((Number) body.get("maxTokens")).intValue() : null;
        Double temperature = body.get("temperature") != null ? ((Number) body.get("temperature")).doubleValue() : null;
        String iconConfig = (String) body.getOrDefault("iconConfig", null);
        String customConfig = (String) body.getOrDefault("customConfig", null);
        return ApiResponse.ok(avatarService.create(instanceName, avatarCode, instanceDesc,
                systemPrompt, modelId, maxTokens, temperature, iconConfig, customConfig));
    }

    @PostMapping("/update")
    public ApiResponse<Map<String, Object>> update(@RequestBody Map<String, Object> body) {
        Long avatarInstanceId = ((Number) body.get("avatarInstanceId")).longValue();
        String instanceName = (String) body.getOrDefault("instanceName", null);
        String avatarCode = (String) body.getOrDefault("avatarCode", null);
        String instanceDesc = (String) body.getOrDefault("instanceDesc", null);
        String systemPrompt = (String) body.getOrDefault("systemPrompt", null);
        String modelId = (String) body.getOrDefault("modelId", null);
        Integer maxTokens = body.get("maxTokens") != null ? ((Number) body.get("maxTokens")).intValue() : null;
        Double temperature = body.get("temperature") != null ? ((Number) body.get("temperature")).doubleValue() : null;
        String iconConfig = (String) body.getOrDefault("iconConfig", null);
        String customConfig = (String) body.getOrDefault("customConfig", null);
        return ApiResponse.ok(avatarService.update(avatarInstanceId, instanceName, avatarCode,
                instanceDesc, systemPrompt, modelId, maxTokens, temperature, iconConfig, customConfig));
    }

    @PostMapping("/toggle-status")
    public ApiResponse<Map<String, Object>> toggleStatus(@RequestBody Map<String, Object> body) {
        Long avatarInstanceId = ((Number) body.get("avatarInstanceId")).longValue();
        String action = (String) body.get("action");
        return ApiResponse.ok(avatarService.toggleStatus(avatarInstanceId, action));
    }

    @PostMapping("/delete")
    public ApiResponse<Void> delete(@RequestBody Map<String, Object> body) {
        Long avatarInstanceId = ((Number) body.get("avatarInstanceId")).longValue();
        boolean forceDelete = body.get("forceDelete") != null
                && Boolean.parseBoolean(body.get("forceDelete").toString());
        avatarService.delete(avatarInstanceId, forceDelete);
        return ApiResponse.ok("Deleted", null);
    }

    // ── Stats & Bound Resources ──

    @PostMapping("/stats")
    public ApiResponse<Map<String, Object>> stats() {
        return ApiResponse.ok(avatarService.stats());
    }

    @PostMapping("/bound-resources")
    public ApiResponse<Map<String, Object>> boundResources(@RequestBody Map<String, Object> body) {
        Long avatarInstanceId = ((Number) body.get("avatarInstanceId")).longValue();
        return ApiResponse.ok(avatarService.boundResources(avatarInstanceId));
    }

    // ── Config Files ──

    @PostMapping("/config-files")
    public ApiResponse<List<Map<String, Object>>> configFiles(@RequestBody Map<String, Object> body) {
        Long avatarInstanceId = ((Number) body.get("avatarInstanceId")).longValue();
        return ApiResponse.ok(avatarService.configFiles(avatarInstanceId));
    }

    @PostMapping("/config-files/create")
    public ApiResponse<Map<String, Object>> createConfigFile(@RequestBody Map<String, Object> body) {
        Long avatarInstanceId = ((Number) body.get("avatarInstanceId")).longValue();
        String fileName = (String) body.get("fileName");
        String fileContent = (String) body.get("fileContent");
        return ApiResponse.ok(avatarService.createConfigFile(avatarInstanceId, fileName, fileContent));
    }

    @PostMapping("/config-files/update")
    public ApiResponse<Map<String, Object>> updateConfigFile(@RequestBody Map<String, Object> body) {
        Long configFileId = ((Number) body.get("avatarConfigFileId")).longValue();
        String fileName = (String) body.getOrDefault("fileName", null);
        String fileContent = (String) body.getOrDefault("fileContent", null);
        String parsedJson = (String) body.getOrDefault("parsedJson", null);
        String parseStatus = (String) body.getOrDefault("parseStatus", null);
        return ApiResponse.ok(avatarService.updateConfigFile(configFileId, fileName, fileContent, parsedJson, parseStatus));
    }
}
