package com.winning.ihs.agentic.modules.workspace.controller;

import com.winning.ihs.agentic.common.response.ApiResponse;
import com.winning.ihs.agentic.modules.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 工作空间 CRUD 控制器。
 */
@RestController
@RequestMapping("/api/workspace")
@RequiredArgsConstructor
public class AgenticWorkspaceController {

    private final WorkspaceService workspaceService;

    @PostMapping("/list")
    public ApiResponse<List<Map<String, Object>>> list(@RequestBody(required = false) Map<String, Object> body) {
        String userId = null;
        if (body != null && body.get("userId") != null) {
            userId = String.valueOf(body.get("userId")).trim();
        }
        return ApiResponse.ok(workspaceService.list(userId));
    }

    @PostMapping("/create")
    public ApiResponse<Map<String, Object>> create(@RequestBody Map<String, Object> body) {
        if (body == null) {
            return ApiResponse.fail("请求体不能为空");
        }
        String name = body.get("name") != null ? String.valueOf(body.get("name")).trim() : "";
        String directory = body.get("directory") != null ? String.valueOf(body.get("directory")).trim() : "";
        if (name.isBlank() || directory.isBlank()) {
            return ApiResponse.fail("name and directory are required");
        }
        String userId = body.get("userId") != null ? String.valueOf(body.get("userId")).trim() : null;
        return ApiResponse.ok(workspaceService.create(name, directory, userId));
    }

    @PostMapping("/update")
    public ApiResponse<Map<String, Object>> update(@RequestBody Map<String, Object> body) {
        if (body == null || body.get("id") == null || body.get("name") == null) {
            return ApiResponse.fail("id and name are required");
        }
        String id = String.valueOf(body.get("id")).trim();
        String name = String.valueOf(body.get("name")).trim();
        if (name.isBlank()) {
            return ApiResponse.fail("name cannot be empty");
        }
        return ApiResponse.ok(workspaceService.updateName(id, name));
    }

    @PostMapping("/delete")
    public ApiResponse<Void> delete(@RequestBody Map<String, Object> body) {
        if (body == null || body.get("id") == null) {
            return ApiResponse.fail("id is required");
        }
        String id = String.valueOf(body.get("id")).trim();
        workspaceService.delete(id);
        return ApiResponse.ok(null);
    }
}
