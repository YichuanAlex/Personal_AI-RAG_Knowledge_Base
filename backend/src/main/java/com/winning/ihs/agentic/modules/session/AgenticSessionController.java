package com.winning.ihs.agentic.modules.session;

import com.winning.ihs.agentic.common.response.ApiResponse;
import com.winning.ihs.agentic.common.response.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/sessions")
@RequiredArgsConstructor
public class AgenticSessionController {

    private final SessionService sessionService;

    @PostMapping("/list")
    public ApiResponse<PageResponse<Map<String, Object>>> list(@RequestBody(required = false) Map<String, Object> body) {
        if (body == null) body = Map.of();
        String keyword = (String) body.getOrDefault("keyword", null);
        Integer status = body.get("status") != null ? ((Number) body.get("status")).intValue() : null;
        String directory = (String) body.getOrDefault("directory", null);
        String ownerType = (String) body.getOrDefault("ownerType", null);
        int page = body.get("page") != null ? ((Number) body.get("page")).intValue() : 1;
        int size = body.get("size") != null ? ((Number) body.get("size")).intValue() : 20;
        return ApiResponse.ok(sessionService.list(keyword, status, directory, ownerType, page, size));
    }

    @GetMapping("/options")
    public ApiResponse<Map<String, Object>> options() {
        return ApiResponse.ok(sessionService.options());
    }

    @PostMapping("/detail")
    public ApiResponse<Map<String, Object>> detail(@RequestBody Map<String, Object> body) {
        String sessionId = (String) body.get("sessionId");
        return ApiResponse.ok(sessionService.detail(sessionId));
    }

    @PostMapping("/create")
    public ApiResponse<Map<String, Object>> create(@RequestBody Map<String, Object> body) {
        String title = (String) body.getOrDefault("title", "");
        Integer avatarInstanceId = body.get("avatarInstanceId") != null
                ? ((Number) body.get("avatarInstanceId")).intValue() : null;
        Integer appAgentId = body.get("appAgentId") != null
                ? ((Number) body.get("appAgentId")).intValue() : null;
        return ApiResponse.ok(sessionService.createSession(title, avatarInstanceId, appAgentId));
    }

    @PostMapping("/update")
    public ApiResponse<Map<String, Object>> update(@RequestBody Map<String, Object> body) {
        String sessionId = (String) body.get("sessionId");
        String title = (String) body.getOrDefault("title", null);
        Integer status = body.get("status") != null ? ((Number) body.get("status")).intValue() : null;
        return ApiResponse.ok(sessionService.updateSession(sessionId, title, status));
    }

    @PostMapping("/delete")
    public ApiResponse<Void> delete(@RequestBody Map<String, Object> body) {
        String sessionId = (String) body.get("sessionId");
        sessionService.deleteSession(sessionId);
        return ApiResponse.ok(null);
    }

    @GetMapping("/_ping")
    public ApiResponse<Map<String, Object>> ping() {
        Map<String, Object> result = new java.util.LinkedHashMap<>();
        result.put("status", "ok");
        result.put("db", "pg");
        return ApiResponse.ok(result);
    }
}
