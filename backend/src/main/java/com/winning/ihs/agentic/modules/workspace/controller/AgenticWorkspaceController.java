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
 * 工作空间 CRUD + 文件树读取控制器。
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

    /**
     * POST /api/workspace/file-tree — 懒加载：读取某级目录的子项。
     * body: { directory: string, subPath?: string }
     * directory 为空或 "default" → default 工作空间
     * subPath 为空 → 返回根目录子项；非空 → 返回 directory/subPath 下子项
     */
    @PostMapping("/file-tree")
    public ApiResponse<List<Map<String, Object>>> fileTree(@RequestBody(required = false) Map<String, Object> body) {
        String directory = null;
        String subPath = null;
        if (body != null) {
            if (body.get("directory") != null) {
                directory = String.valueOf(body.get("directory")).trim();
            }
            if (body.get("subPath") != null) {
                subPath = String.valueOf(body.get("subPath")).trim();
            }
        }
        if (directory == null || directory.isBlank() || "default".equals(directory)) {
            return ApiResponse.ok(workspaceService.listDefaultChildren(subPath));
        }
        return ApiResponse.ok(workspaceService.listChildren(directory, subPath));
    }

    /**
     * POST /api/workspace/file-content — 读取工作空间内某文件内容用于预览。
     * body: { directory?: string, subPath: string }
     * 返回 { name, content, encoding, mimeType, size }（文本类 encoding=text，二进制 encoding=base64）
     */
    @PostMapping("/file-content")
    public ApiResponse<Map<String, Object>> fileContent(@RequestBody(required = false) Map<String, Object> body) {
        if (body == null || body.get("subPath") == null) {
            return ApiResponse.fail("subPath is required");
        }
        String directory = body.get("directory") != null ? String.valueOf(body.get("directory")).trim() : null;
        String subPath = String.valueOf(body.get("subPath")).trim();
        if (subPath.isBlank()) {
            return ApiResponse.fail("subPath is required");
        }
        return ApiResponse.ok(workspaceService.readFileContent(directory, subPath));
    }

    /**
     * POST /api/workspace/file-delete — 物理删除工作空间内文件或目录（目录递归删除）。
     * body: { directory?: string, subPath: string }
     */
    @PostMapping("/file-delete")
    public ApiResponse<Void> fileDelete(@RequestBody(required = false) Map<String, Object> body) {
        if (body == null || body.get("subPath") == null) {
            return ApiResponse.fail("subPath is required");
        }
        String directory = body.get("directory") != null ? String.valueOf(body.get("directory")).trim() : null;
        String subPath = String.valueOf(body.get("subPath")).trim();
        if (subPath.isBlank()) {
            return ApiResponse.fail("subPath is required");
        }
        workspaceService.deleteFileOrDir(directory, subPath);
        return ApiResponse.ok(null);
    }

    /**
     * POST /api/workspace/file-rename — 重命名工作空间内文件或目录（仅改最后一级名称）。
     * body: { directory?: string, subPath: string, newName: string }
     */
    @PostMapping("/file-rename")
    public ApiResponse<Map<String, Object>> fileRename(@RequestBody(required = false) Map<String, Object> body) {
        if (body == null || body.get("subPath") == null || body.get("newName") == null) {
            return ApiResponse.fail("subPath and newName are required");
        }
        String directory = body.get("directory") != null ? String.valueOf(body.get("directory")).trim() : null;
        String subPath = String.valueOf(body.get("subPath")).trim();
        String newName = String.valueOf(body.get("newName")).trim();
        if (subPath.isBlank() || newName.isBlank()) {
            return ApiResponse.fail("subPath and newName are required");
        }
        return ApiResponse.ok(workspaceService.renameFileOrDir(directory, subPath, newName));
    }
}
