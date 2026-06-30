package com.winning.ihs.agentic.modules.workspace.service;

import com.winning.ihs.agentic.common.exception.AppException;
import com.winning.ihs.agentic.modules.workspace.mapper.AgenticWorkspaceMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.io.UncheckedIOException;

/**
 * 工作空间管理服务 — CRUD + 文件树懒加载（展开某级时只读取该级子项）。
 */
@Service("agenticWorkspaceService")
@RequiredArgsConstructor
public class WorkspaceService {

    private final AgenticWorkspaceMapper workspaceMapper;

    @Value("${agentrt.dgspace.repo-root:}")
    private String dgspaceRepoRootConfig;

    private static final String LOCAL_USER = "local-user";
    private static final String AGENT_SCOPE_PREFIX = "agent-";
    private static final String USER_SCOPE_PREFIX = "user-";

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

    /** 文本类扩展名：内容以 UTF-8 字符串返回 */
    private static final Set<String> TEXT_EXTS = Set.of(
            "md", "markdown", "txt", "csv", "tsv", "sql", "json", "xml", "yaml", "yml",
            "log", "js", "ts", "jsx", "tsx", "java", "py", "sh", "properties", "ini",
            "html", "htm", "css", "scss", "less", "vue", "go", "rs", "c", "cpp", "h",
            "conf", "toml", "env"
    );

    /** 二进制类扩展名 → mime 映射（未命中则按 application/octet-stream + base64 返回） */
    private static final Map<String, String> BINARY_MIMES = Map.ofEntries(
            Map.entry("pdf", "application/pdf"),
            Map.entry("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
            Map.entry("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
            Map.entry("pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation"),
            Map.entry("doc", "application/msword"),
            Map.entry("xls", "application/vnd.ms-excel"),
            Map.entry("ppt", "application/vnd.ms-powerpoint"),
            Map.entry("png", "image/png"),
            Map.entry("jpg", "image/jpeg"),
            Map.entry("jpeg", "image/jpeg"),
            Map.entry("gif", "image/gif"),
            Map.entry("webp", "image/webp"),
            Map.entry("bmp", "image/bmp"),
            Map.entry("svg", "image/svg+xml"),
            Map.entry("zip", "application/zip")
    );

    private static final long MAX_FILE_SIZE = 10L * 1024 * 1024; // 10MB

    /**
     * 读取工作空间内某文件内容。directory 为空或 "default" → default 工作空间。
     * 返回 { name, content, encoding, mimeType, size }，文本类 encoding=text，二进制 encoding=base64。
     */
    public Map<String, Object> readFileContent(String directory, String subPath) {
        if (subPath == null || subPath.isBlank()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "subPath 不能为空");
        }
        Path sub = Paths.get(subPath);
        if (sub.isAbsolute()) {
            Path target = sub.normalize();
            assertAllowedReadTarget(target);
            return doReadFileAt(target);
        }
        Path root = (directory == null || directory.isBlank() || "default".equals(directory))
                ? resolveDefaultRoot() : resolveWorkspaceRoot(directory);
        return doReadFileContent(root, subPath);
    }

    /**
     * 物理删除工作空间内文件或目录。directory 为空或 "default" → default 工作空间。
     * 目录会递归删除其下全部内容。
     */
    public void deleteFileOrDir(String directory, String subPath) {
        Path root = (directory == null || directory.isBlank() || "default".equals(directory))
                ? resolveDefaultRoot() : resolveWorkspaceRoot(directory);
        doDeleteFileOrDir(root, subPath);
    }

    /**
     * 重命名工作空间内文件或目录（仅改最后一级名称）。directory 为空或 "default" → default 工作空间。
     * 返回 { name, path, type }。
     */
    public Map<String, Object> renameFileOrDir(String directory, String subPath, String newName) {
        Path root = (directory == null || directory.isBlank() || "default".equals(directory))
                ? resolveDefaultRoot() : resolveWorkspaceRoot(directory);
        return doRenameFileOrDir(root, subPath, newName);
    }

    private Map<String, Object> doRenameFileOrDir(Path root, String subPath, String newName) {
        if (subPath == null || subPath.isBlank()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "subPath 不能为空");
        }
        if (newName == null || newName.isBlank()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "newName 不能为空");
        }
        String trimmed = newName.trim();
        if (trimmed.isEmpty() || ".".equals(trimmed) || "..".equals(trimmed)
                || trimmed.contains("/") || trimmed.contains("\\")) {
            throw new AppException(HttpStatus.BAD_REQUEST, "非法名称");
        }
        Path target = root.resolve(subPath).normalize();
        Path normalizedRoot = root.normalize();
        if (!target.startsWith(normalizedRoot)) {
            throw new AppException(HttpStatus.BAD_REQUEST, "非法路径");
        }
        if (target.equals(normalizedRoot)) {
            throw new AppException(HttpStatus.BAD_REQUEST, "不能重命名工作空间根目录");
        }
        if (!Files.exists(target)) {
            throw new AppException(HttpStatus.NOT_FOUND, "文件或目录不存在: " + subPath);
        }
        Path parent = target.getParent();
        if (parent == null) {
            throw new AppException(HttpStatus.BAD_REQUEST, "非法路径");
        }
        Path dest = parent.resolve(trimmed).normalize();
        if (!dest.startsWith(normalizedRoot)) {
            throw new AppException(HttpStatus.BAD_REQUEST, "非法路径");
        }
        if (dest.equals(target)) {
            Map<String, Object> same = new LinkedHashMap<>();
            same.put("name", target.getFileName().toString());
            same.put("path", normalizedRoot.relativize(target).toString().replace('\\', '/'));
            same.put("type", Files.isDirectory(target) ? "dir" : "file");
            return same;
        }
        if (Files.exists(dest)) {
            throw new AppException(HttpStatus.CONFLICT, "目标名称已存在: " + trimmed);
        }
        try {
            Files.move(target, dest);
        } catch (IOException e) {
            throw new AppException(HttpStatus.INTERNAL_SERVER_ERROR, "重命名失败: " + e.getMessage());
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("name", trimmed);
        result.put("path", normalizedRoot.relativize(dest).toString().replace('\\', '/'));
        result.put("type", Files.isDirectory(dest) ? "dir" : "file");
        return result;
    }

    private void doDeleteFileOrDir(Path root, String subPath) {
        if (subPath == null || subPath.isBlank()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "subPath 不能为空");
        }
        Path target = root.resolve(subPath).normalize();
        Path normalizedRoot = root.normalize();
        if (!target.startsWith(normalizedRoot)) {
            throw new AppException(HttpStatus.BAD_REQUEST, "非法路径");
        }
        if (target.equals(normalizedRoot)) {
            throw new AppException(HttpStatus.BAD_REQUEST, "不能删除工作空间根目录");
        }
        if (!Files.exists(target)) {
            throw new AppException(HttpStatus.NOT_FOUND, "文件或目录不存在: " + subPath);
        }
        try {
            if (Files.isDirectory(target)) {
                try (var walk = Files.walk(target)) {
                    walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                        try {
                            Files.delete(p);
                        } catch (IOException e) {
                            throw new UncheckedIOException(e);
                        }
                    });
                }
            } else {
                Files.delete(target);
            }
        } catch (IOException | UncheckedIOException e) {
            throw new AppException(HttpStatus.INTERNAL_SERVER_ERROR, "删除失败: " + e.getMessage());
        }
    }

    private Map<String, Object> doReadFileContent(Path root, String subPath) {
        if (subPath == null || subPath.isBlank()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "subPath 不能为空");
        }
        Path target = root.resolve(subPath).normalize();
        if (!target.startsWith(root.normalize())) {
            throw new AppException(HttpStatus.BAD_REQUEST, "非法路径");
        }
        return doReadFileAt(target);
    }

    private Map<String, Object> doReadFileAt(Path target) {
        if (!Files.exists(target)) {
            throw new AppException(HttpStatus.NOT_FOUND, "文件不存在: " + target);
        }
        if (Files.isDirectory(target)) {
            throw new AppException(HttpStatus.BAD_REQUEST, "目标是一个目录，无法预览: " + target);
        }
        try {
            long size = Files.size(target);
            if (size > MAX_FILE_SIZE) {
                throw new AppException(HttpStatus.PAYLOAD_TOO_LARGE, "文件过大（>10MB），不支持预览: " + size);
            }
            String name = target.getFileName().toString();
            String ext = name.contains(".") ? name.substring(name.lastIndexOf(".") + 1).toLowerCase() : "";
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("name", name);
            result.put("size", size);
            if (TEXT_EXTS.contains(ext)) {
                String content = Files.readString(target, StandardCharsets.UTF_8);
                result.put("content", content);
                result.put("encoding", "text");
                result.put("mimeType", guessTextMime(ext));
            } else {
                byte[] bytes = Files.readAllBytes(target);
                String base64 = Base64.getEncoder().encodeToString(bytes);
                result.put("content", base64);
                result.put("encoding", "base64");
                result.put("mimeType", BINARY_MIMES.getOrDefault(ext, "application/octet-stream"));
            }
            return result;
        } catch (IOException e) {
            throw new AppException(HttpStatus.INTERNAL_SERVER_ERROR, "读取文件失败: " + e.getMessage());
        }
    }

    private static String guessTextMime(String ext) {
        switch (ext) {
            case "md": case "markdown": return "text/markdown";
            case "json": return "application/json";
            case "xml": return "application/xml";
            case "html": case "htm": return "text/html";
            case "css": return "text/css";
            case "csv": return "text/csv";
            case "svg": return "image/svg+xml";
            default: return "text/plain";
        }
    }

    private Path resolveWorkspaceRoot(String directory) {
        if (directory == null || directory.isBlank() || "default".equals(directory)) {
            return resolveDefaultRoot();
        }
        Path asPath = Paths.get(directory);
        if (Files.exists(asPath) && Files.isDirectory(asPath)) {
            return asPath.normalize();
        }
        Path alias = resolveScopeAliasRoot(directory);
        if (alias != null) {
            return alias;
        }
        throw new AppException(HttpStatus.NOT_FOUND, "工作空间目录不存在: " + directory);
    }

    /** 物料库 job scope 别名：agent-composer → {repo}/agents/composer */
    private Path resolveScopeAliasRoot(String directory) {
        Path repoRoot = resolveDefaultRoot();
        if (directory.startsWith(AGENT_SCOPE_PREFIX)) {
            String agentId = directory.substring(AGENT_SCOPE_PREFIX.length()).trim();
            if (!agentId.isEmpty()) {
                Path agentRoot = repoRoot.resolve("agents").resolve(agentId).normalize();
                if (Files.exists(agentRoot) && Files.isDirectory(agentRoot)) {
                    return agentRoot;
                }
            }
        }
        if ("system".equals(directory)) {
            Path systemRoot = repoRoot.resolve("system").normalize();
            if (Files.exists(systemRoot) && Files.isDirectory(systemRoot)) {
                return systemRoot;
            }
        }
        if (directory.startsWith(USER_SCOPE_PREFIX)) {
            String userCode = directory.substring(USER_SCOPE_PREFIX.length()).trim();
            if (!userCode.isEmpty()) {
                Path userRoot = repoRoot.resolve("doppel").resolve(userCode).normalize();
                if (Files.exists(userRoot) && Files.isDirectory(userRoot)) {
                    return userRoot;
                }
            }
        }
        return null;
    }

    private void assertAllowedReadTarget(Path target) {
        if (!Files.exists(target)) {
            throw new AppException(HttpStatus.NOT_FOUND, "文件不存在: " + target);
        }
        Path normalized = target.normalize();
        Path defaultRoot = resolveDefaultRoot().normalize();
        if (normalized.startsWith(defaultRoot)) {
            return;
        }
        for (Map<String, Object> ws : workspaceMapper.listAll()) {
            Object dirObj = ws.get("directory");
            if (dirObj == null) {
                continue;
            }
            String dir = String.valueOf(dirObj).trim();
            if (dir.isEmpty()) {
                continue;
            }
            Path wsRoot = Paths.get(dir).toAbsolutePath().normalize();
            if (Files.exists(wsRoot) && normalized.startsWith(wsRoot)) {
                return;
            }
        }
        throw new AppException(HttpStatus.BAD_REQUEST, "非法路径");
    }

    private Path resolveDefaultRoot() {
        // default 工作空间 = dgspace 数据目录（agentrt 空间根目录）
        if (dgspaceRepoRootConfig != null && !dgspaceRepoRootConfig.isBlank()) {
            Path root = Paths.get(dgspaceRepoRootConfig).toAbsolutePath().normalize();
            if (Files.exists(root) && Files.isDirectory(root)) {
                return root;
            }
        }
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
            node.put("mtime", Files.getLastModifiedTime(p).toMillis());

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
