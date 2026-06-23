package com.winning.ihs.agentic.modules.memory;

import com.winning.ihs.agentic.common.response.ApiResponse;
import com.winning.ihs.agentic.common.response.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/memories")
@RequiredArgsConstructor
public class AgenticMemoryController {

    private final MemoryService memoryService;

    @PostMapping("/directory")
    public ApiResponse<Map<String, Object>> directory(@RequestBody(required = false) Map<String, Object> body) {
        String directory = body != null ? (String) body.get("directory") : null;
        return ApiResponse.ok(memoryService.directory(directory));
    }

    @PostMapping("/list")
    public ApiResponse<PageResponse<Map<String, Object>>> list(@RequestBody Map<String, Object> body) {
        String directory = (String) body.get("directory");
        String keyword = (String) body.getOrDefault("keyword", null);
        String type = (String) body.getOrDefault("type", null);
        int page = body.get("page") != null ? ((Number) body.get("page")).intValue() : 1;
        int size = body.get("size") != null ? ((Number) body.get("size")).intValue() : 20;
        return ApiResponse.ok(memoryService.list(directory, keyword, type, page, size));
    }

    @PostMapping("/detail")
    public ApiResponse<Map<String, Object>> detail(@RequestBody Map<String, Object> body) {
        String id = (String) body.get("id");
        return ApiResponse.ok(memoryService.detail(id));
    }

    @PostMapping("/archives")
    public ApiResponse<PageResponse<Map<String, Object>>> archives(@RequestBody Map<String, Object> body) {
        String directory = (String) body.get("directory");
        int page = body.get("page") != null ? ((Number) body.get("page")).intValue() : 1;
        int size = body.get("size") != null ? ((Number) body.get("size")).intValue() : 20;
        return ApiResponse.ok(memoryService.archives(directory, page, size));
    }

    @PostMapping("/audits")
    public ApiResponse<List<Map<String, Object>>> audits(@RequestBody Map<String, Object> body) {
        String directory = (String) body.get("directory");
        return ApiResponse.ok(memoryService.audits(directory));
    }

    @PostMapping("/create")
    public ApiResponse<Map<String, Object>> create(@RequestBody Map<String, Object> body) {
        String directory = (String) body.get("directory");
        String userId = (String) body.getOrDefault("userId", null);
        String path = (String) body.getOrDefault("path", null);
        String content = (String) body.get("content");
        String memoryType = (String) body.get("memoryType");
        String description = (String) body.getOrDefault("description", null);
        Double confidence = body.get("confidence") != null ? ((Number) body.get("confidence")).doubleValue() : null;
        String source = (String) body.getOrDefault("source", null);
        String metadata = (String) body.getOrDefault("metadata", null);
        return ApiResponse.ok(memoryService.create(directory, userId, path, content, memoryType,
                description, confidence, source, metadata));
    }

    @PostMapping("/update")
    public ApiResponse<Map<String, Object>> update(@RequestBody Map<String, Object> body) {
        String id = (String) body.get("id");
        String content = (String) body.getOrDefault("content", null);
        String description = (String) body.getOrDefault("description", null);
        Double confidence = body.get("confidence") != null ? ((Number) body.get("confidence")).doubleValue() : null;
        return ApiResponse.ok(memoryService.update(id, content, description, confidence));
    }

    @PostMapping("/delete")
    public ApiResponse<Void> delete(@RequestBody Map<String, Object> body) {
        String id = (String) body.get("id");
        memoryService.delete(id);
        return ApiResponse.ok("Memory deleted", null);
    }
}
