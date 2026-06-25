package com.winning.ihs.agentic.modules.memory;

import com.winning.ihs.agentic.common.response.ApiResponse;
import com.winning.ihs.agentic.common.response.PageResponse;
import com.winning.ihs.agentic.modules.memory.dto.*;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/memories")
@RequiredArgsConstructor
public class AgenticMemoryController {

    private final MemoryManagementService memoryManagementService;

    @PostMapping("/summary")
    public ApiResponse<MemorySummaryView> summary(@RequestBody MemorySummaryRequest req) {
        return ApiResponse.ok(memoryManagementService.summary(req.getDirectory(), req.getUserId()));
    }

    /** @deprecated use /summary */
    @PostMapping("/directory")
    public ApiResponse<Map<String, Object>> directory(@RequestBody(required = false) MemorySummaryRequest req) {
        MemorySummaryView view = memoryManagementService.summary(
                req != null ? req.getDirectory() : null,
                req != null ? req.getUserId() : null);
        return ApiResponse.ok(Map.of(
                "directory", view.getDirectory(),
                "totalMemoryCount", view.getTotalMemoryCount(),
                "types", view.getTypes() != null ? view.getTypes() : Map.of()));
    }

    @PostMapping("/list")
    public ApiResponse<PageResponse<MemoryView>> list(@RequestBody MemoryListRequest req) {
        return ApiResponse.ok(memoryManagementService.list(req));
    }

    @PostMapping("/detail")
    public ApiResponse<MemoryView> detail(@RequestBody MemoryDetailRequest req) {
        return ApiResponse.ok(memoryManagementService.detail(req.getId(), req.getDirectory()));
    }

    @PostMapping("/create")
    public ApiResponse<MemoryView> create(@RequestBody MemoryCreateRequest req) {
        return ApiResponse.ok(memoryManagementService.create(req));
    }

    @PostMapping("/update")
    public ApiResponse<MemoryView> update(@RequestBody MemoryUpdateRequest req) {
        return ApiResponse.ok(memoryManagementService.update(req));
    }

    @PostMapping("/archive")
    public ApiResponse<Void> archive(@RequestBody MemoryIdRequest req) {
        memoryManagementService.archive(req.getId());
        return ApiResponse.ok("Memory archived", null);
    }

    @PostMapping("/restore")
    public ApiResponse<Void> restore(@RequestBody MemoryIdRequest req) {
        memoryManagementService.restore(req.getId());
        return ApiResponse.ok("Memory restored", null);
    }

    @PostMapping("/delete")
    public ApiResponse<Void> delete(@RequestBody MemoryIdRequest req) {
        memoryManagementService.delete(req.getId());
        return ApiResponse.ok("Memory deleted", null);
    }
}
