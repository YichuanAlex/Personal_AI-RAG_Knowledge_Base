package com.winning.ihs.agentic.modules.workspace.service;

import com.winning.ihs.agentic.common.exception.AppException;
import com.winning.ihs.agentic.modules.workspace.mapper.AgenticWorkspaceMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 工作空间管理服务 — CRUD + 文件树懒加载（展开某级时只读取该级子项）。
 */
@Service("agenticWorkspaceService")
@RequiredArgsConstructor
public class WorkspaceService {

    private final AgenticWorkspaceMapper workspaceMapper;

    private static final String LOCAL_USER = "local-user";

    // ── CRUD ──

    public List<Map<String, Object>> list(String userId) {
        if (userId != null && !userId.isBlank()) {
            return workspaceMapper.listByUserId(userId);
        }
        return workspaceMapper.listAll();
    }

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

    public void delete(String id) {
        int rows = workspaceMapper.deleteById(id);
        if (rows == 0) {
            throw new AppException(HttpStatus.NOT_FOUND, "工作空间不存在: " + id);
        }
    }

    // ── 文件树懒加载 ──

    /**
     * 读取工作空间根目录的直接子项（一级）。
     * subPath 为空时返回根目录子项，非空时返回 directory/subPath 下的子项。
     */
    public List<Map<String, Object>> listChildren(String directory, String subPath) {
        Path root = resolveWorkspaceRoot(directory);
        Path target = subPath != null && !subPath.isBlank()
                ? root.resolve(subPath) : root;

        if (!Files.exists(target) || !Files.isDirectory(target)) {
            throw new AppException(HttpStatus.NOT_FOUND, "目录不存在或不可访问: " + target);
        }

        // 安全检查：target 必须在 root 下（防止路径遍历）
        if (!target.normalize().startsWith(root.normalize())) {
            throw new AppException(HttpStatus.BAD_REQUEST, "非法路径");
        }

        try {
            return readChildren(root, target);
        } catch (IOException e) {
            throw new AppException(HttpStatus.INTERNAL_SERVER_ERROR, "读取目录失败: " + e.getMessage());
        }
    }

    /**
     * 读取 default 工作空间的子项。
     */
    public List<Map<String, Object>> listDefaultChildren(String subPath) {
        Path root = resolveDefaultRoot();
        Path target = subPath != null && !subPath.isBlank()
                ? root.resolve(subPath) : root;

        if (!Files.exists(target) || !Files.isDirectory(target)) {
            throw new AppException(HttpStatus.NOT_FOUND, "目录不存在或不可访问: " + target);
        }
        if (!target.normalize().startsWith(root.normalize())) {
            throw new AppException(HttpStatus.BAD_REQUEST, "非法路径");
        }

        try {
            return readChildren(root, target);
        } catch (IOException e) {
            throw new AppException(HttpStatus.INTERNAL_SERVER_ERROR, "读取目录失败: " + e.getMessage());
        }
    }

    // ── 内部方法 ──

    private Path resolveWorkspaceRoot(String directory) {
        Path root = Paths.get(directory);
        if (!Files.exists(root) || !Files.isDirectory(root)) {
            throw new AppException(HttpStatus.NOT_FOUND, "工作空间目录不存在: " + directory);
        }
        return root.normalize();
    }

    private Path resolveDefaultRoot() {
        // default 工作空间 = dgspace 数据目录（agentrt 空间根目录）
        // 优先查找 dgspace.repo-root 配置，再尝试项目根下的 dgspace 子目录，再 .run/dgspace
        String repoRoot = System.getProperty("agentrt.dgspace.repo-root", "");
        if (!repoRoot.isBlank()) {
            Path root = Paths.get(repoRoot).normalize();
            if (Files.exists(root) && Files.isDirectory(root)) {
                return root;
            }
        }
        Path projectDgspace = Paths.get("dgspace").normalize();
        if (Files.exists(projectDgspace) && Files.isDirectory(projectDgspace)) {
            return projectDgspace;
        }
        Path runDgspace = Paths.get(".run", "dgspace").normalize();
        if (Files.exists(runDgspace) && Files.isDirectory(runDgspace)) {
            return runDgspace;
        }
        Path runData = Paths.get(".run", "data").normalize();
        if (Files.exists(runData) && Files.isDirectory(runData)) {
            return runData;
        }
        return Paths.get(".").normalize();
    }

    /**
     * 只读取 target 目录下的直接子项，不递归。目录在前文件在后。
     */
    private List<Map<String, Object>> readChildren(Path root, Path target) throws IOException {
        List<Path> sorted = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(target)) {
            for (Path p : stream) {
                if (p.getFileName().toString().startsWith(".")) continue;
                sorted.add(p);
            }
        }
        sorted.sort((a, b) -> {
            boolean aDir = Files.isDirectory(a);
            boolean bDir = Files.isDirectory(b);
            if (aDir != bDir) return aDir ? -1 : 1;
            return a.getFileName().toString().compareToIgnoreCase(b.getFileName().toString());
        });

        List<Map<String, Object>> result = new ArrayList<>();
        for (Path p : sorted) {
            String name = p.getFileName().toString();
            String relativePath = root.relativize(p).toString();
            boolean isDir = Files.isDirectory(p);

            Map<String, Object> node = new LinkedHashMap<>();
            node.put("name", name);
            node.put("path", relativePath.replace('\\', '/'));
            node.put("type", isDir ? "dir" : "file");

            if (!isDir) {
                node.put("size", Files.size(p));
                String ext = name.contains(".") ? name.substring(name.lastIndexOf(".") + 1) : "";
                node.put("ext", ext.toLowerCase());
            }
            result.add(node);
        }
        return result;
    }
}
