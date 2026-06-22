package com.winning.ihs.agentic.modules.skill.controller;

import com.winning.ihs.agentic.common.response.ApiResponse;
import com.winning.ihs.agentic.common.response.PageResponse;
import com.winning.ihs.agentic.modules.skill.service.SkillService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/skills")
@RequiredArgsConstructor
public class AgenticSkillController {

    private final SkillService skillService;

    @PostMapping("/list")
    public ApiResponse<PageResponse<Map<String, Object>>> list(@RequestBody(required = false) Map<String, Object> params) {
        if (params == null) params = Map.of();
        String keyword = params.get("keyword") != null ? (String) params.get("keyword") : null;
        Integer skillStatus = params.get("skillStatus") != null ? ((Number) params.get("skillStatus")).intValue() : null;
        String resourceScope = params.get("resourceScope") != null ? (String) params.get("resourceScope") : null;
        String currentUserId = params.get("currentUserId") != null ? (String) params.get("currentUserId") : null;
        int page = params.get("page") != null ? ((Number) params.get("page")).intValue() : 1;
        int size = params.get("size") != null ? ((Number) params.get("size")).intValue() : 10;
        return ApiResponse.ok(skillService.list(keyword, skillStatus, resourceScope, currentUserId, page, size));
    }

    @GetMapping("/{id}")
    public ApiResponse<Map<String, Object>> getById(@PathVariable Long id) {
        return ApiResponse.ok(skillService.getById(id));
    }

    @PostMapping("/create")
    public ApiResponse<Map<String, Object>> create(@RequestBody Map<String, Object> params) {
        String name = (String) params.get("skillName");
        String code = (String) params.get("skillCode");
        String desc = params.get("skillDesc") != null ? (String) params.get("skillDesc") : null;
        Integer type = params.get("skillType") != null ? ((Number) params.get("skillType")).intValue() : null;
        String triggerMode = params.get("triggerMode") != null ? (String) params.get("triggerMode") : null;
        String config = params.get("config") != null ? (String) params.get("config") : null;
        String resourceScope = params.get("resourceScope") != null ? (String) params.get("resourceScope") : null;
        Long ownerAppAgentId = params.get("ownerAppAgentId") != null ? ((Number) params.get("ownerAppAgentId")).longValue() : null;
        Long ownerAvatarInstanceId = params.get("ownerAvatarInstanceId") != null ? ((Number) params.get("ownerAvatarInstanceId")).longValue() : null;
        return ApiResponse.ok(skillService.create(name, code, desc, type, triggerMode, config, resourceScope, ownerAppAgentId, ownerAvatarInstanceId));
    }

    @PutMapping("/{id}")
    public ApiResponse<Map<String, Object>> update(@PathVariable Long id, @RequestBody Map<String, Object> params) {
        return ApiResponse.ok(skillService.update(id, params));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable Long id, @RequestParam(defaultValue = "false") boolean forceUnbind) {
        skillService.delete(id, forceUnbind);
        return ApiResponse.ok(null);
    }

    @PostMapping("/{id}/publish")
    public ApiResponse<Void> publish(@PathVariable Long id) {
        skillService.publish(id);
        return ApiResponse.ok(null);
    }

    @PostMapping("/{id}/disable")
    public ApiResponse<Void> disable(@PathVariable Long id) {
        skillService.disable(id);
        return ApiResponse.ok(null);
    }

    @PostMapping("/app-agent/list")
    public ApiResponse<List<Map<String, Object>>> listAppAgentSkills(@RequestBody Map<String, Object> params) {
        Long appAgentId = ((Number) params.get("appAgentId")).longValue();
        return ApiResponse.ok(skillService.listAppAgentSkills(appAgentId));
    }

    @PostMapping("/app-agent/bind")
    public ApiResponse<Void> bindAppAgent(@RequestBody Map<String, Object> params) {
        Long appAgentId = ((Number) params.get("appAgentId")).longValue();
        Long skillId = ((Number) params.get("skillId")).longValue();
        String config = params.get("config") != null ? (String) params.get("config") : null;
        skillService.bindAppAgent(appAgentId, skillId, config);
        return ApiResponse.ok(null);
    }

    @PostMapping("/app-agent/unbind")
    public ApiResponse<Void> unbindAppAgent(@RequestBody Map<String, Object> params) {
        Long appAgentId = ((Number) params.get("appAgentId")).longValue();
        Long skillId = ((Number) params.get("skillId")).longValue();
        skillService.unbindAppAgent(appAgentId, skillId);
        return ApiResponse.ok(null);
    }

    @PostMapping("/avatar-instance/list")
    public ApiResponse<List<Map<String, Object>>> listAvatarInstanceSkills(@RequestBody Map<String, Object> params) {
        Long avatarInstanceId = ((Number) params.get("avatarInstanceId")).longValue();
        return ApiResponse.ok(skillService.listAvatarInstanceSkills(avatarInstanceId));
    }

    @PostMapping("/avatar-instance/bind")
    public ApiResponse<Void> bindAvatarInstance(@RequestBody Map<String, Object> params) {
        Long avatarInstanceId = ((Number) params.get("avatarInstanceId")).longValue();
        Long skillId = ((Number) params.get("skillId")).longValue();
        String config = params.get("config") != null ? (String) params.get("config") : null;
        skillService.bindAvatarInstance(avatarInstanceId, skillId, config);
        return ApiResponse.ok(null);
    }

    @PostMapping("/avatar-instance/unbind")
    public ApiResponse<Void> unbindAvatarInstance(@RequestBody Map<String, Object> params) {
        Long avatarInstanceId = ((Number) params.get("avatarInstanceId")).longValue();
        Long skillId = ((Number) params.get("skillId")).longValue();
        skillService.unbindAvatarInstance(avatarInstanceId, skillId);
        return ApiResponse.ok(null);
    }

    @PostMapping("/avatar-instance/toggle")
    public ApiResponse<Void> toggleAvatarBinding(@RequestBody Map<String, Object> params) {
        Long avatarInstanceId = ((Number) params.get("avatarInstanceId")).longValue();
        Long skillId = ((Number) params.get("skillId")).longValue();
        Integer isEnabled = ((Number) params.get("isEnabled")).intValue();
        skillService.toggleAvatarBinding(avatarInstanceId, skillId, isEnabled);
        return ApiResponse.ok(null);
    }
}
