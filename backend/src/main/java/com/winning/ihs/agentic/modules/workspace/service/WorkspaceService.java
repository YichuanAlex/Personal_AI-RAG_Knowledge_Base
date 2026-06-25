package com.winning.ihs.agentic.modules.workspace.service;

import com.winning.ihs.agentic.common.exception.AppException;
import com.winning.ihs.agentic.modules.workspace.mapper.AgenticWorkspaceMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 工作空间管理服务 — 用户打开的本地工作空间目录的 CRUD。
 * DB-only，无 Storage 文件模式。
 */
@Service("agenticWorkspaceService")
@RequiredArgsConstructor
public class WorkspaceService {

    private final AgenticWorkspaceMapper workspaceMapper;

    private static final String LOCAL_USER = "local-user";

    /**
     * 列出所有工作空间（userId 为 null 时返回全部）。
     */
    public List<Map<String, Object>> list(String userId) {
        if (userId != null && !userId.isBlank()) {
            return workspaceMapper.listByUserId(userId);
        }
        return workspaceMapper.listAll();
    }

    /**
     * 创建新工作空间。如果已存在相同 directory，则更新名称。
     */
    public Map<String, Object> create(String name, String directory, String userId) {
        Map<String, Object> existing = workspaceMapper.getByDirectory(directory);
        if (existing != null) {
            String updatedAt = String.valueOf(System.currentTimeMillis());
            workspaceMapper.updateName((String) existing.get("id"), name, updatedAt);
            return workspaceMapper.getByDirectory(directory);
        }

        String id = "ws_" + UUID.randomUUID().toString().replace("-", "").substring(0, 26);
        String now = String.valueOf(System.currentTimeMillis());
        String effectiveUserId = (userId != null && !userId.isBlank()) ? userId : LOCAL_USER;

        workspaceMapper.insert(id, name, directory, effectiveUserId, now, now);
        return workspaceMapper.getByDirectory(directory);
    }

    /**
     * 更新工作空间名称。
     */
    public Map<String, Object> updateName(String id, String name) {
        List<Map<String, Object>> all = workspaceMapper.listAll();
        Map<String, Object> target = null;
        for (Map<String, Object> ws : all) {
            if (ws.get("id").equals(id)) {
                target = ws;
                break;
            }
        }
        if (target == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "工作空间不存在: " + id);
        }

        String updatedAt = String.valueOf(System.currentTimeMillis());
        workspaceMapper.updateName(id, name, updatedAt);
        return workspaceMapper.getByDirectory((String) target.get("directory"));
    }

    /**
     * 删除工作空间。
     */
    public void delete(String id) {
        int rows = workspaceMapper.deleteById(id);
        if (rows == 0) {
            throw new AppException(HttpStatus.NOT_FOUND, "工作空间不存在: " + id);
        }
    }
}
