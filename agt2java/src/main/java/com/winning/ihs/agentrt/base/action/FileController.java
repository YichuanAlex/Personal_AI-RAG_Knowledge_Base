package com.winning.ihs.agentrt.base.action;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.model.Result;
import com.winning.ihs.agentrt.core.project.Instance;
import com.winning.ihs.agentrt.core.project.Vcs;
import org.springframework.web.bind.annotation.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * File 路由 — 对齐 TS apihub segment: file。
 *
 * TS apihub 对应:
 * - file.list   → GET /file?path=          ✅
 * - file.read   → GET /file/content?path=   ✅
 * - file.status → GET /file/status          ✅
 */
@RestController
@RequestMapping("/file")
public class FileController {
    /** 服务端统一日志记录器 */
    private static final Logger log =
            LoggerFactory.getLogger(FileController.class);

    /**
     * GET /file — 列出文件目录树，对齐 TS file.list。
     * 递归读取目录结构，限制 maxDepth=3。
     */
    @GetMapping
    public Result<List<Map<String, Object>>> fileList(
            @RequestParam String path,
            @RequestParam(required = false) String directory) {
        String cwd = resolveDirectory(directory);
        log.info("File list: path={}, cwd={}", path, cwd);

        Path target = Path.of(cwd, path);
        if (!Files.exists(target)) {
            return Result.error(404, "Path not found: " + path);
        }

        List<Map<String, Object>> nodes = new ArrayList<>();
        try {
            FileTreeBuilder.buildFileTree(target, nodes, 3);
        } catch (Exception e) {
            log.warn("File list failed: {}", e.getMessage());
            return Result.error("Failed to list files: " + e.getMessage());
        }

        return Result.success(nodes);
    }

    /**
     * GET /file/content — 读取文件内容，对齐 TS file.read。
     * 支持 withDiff 参数获取 git diff。
     */
    @GetMapping("/content")
    public Result<Map<String, Object>> fileContent(
            @RequestParam String path,
            @RequestParam(required = false) Boolean withDiff,
            @RequestParam(required = false) String directory) {
        String cwd = resolveDirectory(directory);
        log.info("File content: path={}, withDiff={}, cwd={}", path, withDiff, cwd);

        Path target = Path.of(cwd, path);
        if (!Files.exists(target)) {
            return Result.error(404, "File not found: " + path);
        }

        try {
            // 检测文件类型
            String contentType = Files.probeContentType(target);
            boolean isBinary = contentType != null && !contentType.startsWith("text/")
                    && !contentType.equals("application/json") && !contentType.equals("application/xml");

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("type", isBinary ? "binary" : "text");
            result.put("mimeType", contentType);

            if (!isBinary) {
                String content = Files.readString(target);
                result.put("content", content);

                // withDiff — 返回 git diff for 该文件
                if (withDiff != null && withDiff) {
                    String diff = Vcs.diff(cwd);
                    // 过滤只包含该文件的 diff
                    String fileDiff = FileTreeBuilder.filterDiffForFile(diff, path);
                    result.put("diff", fileDiff);
                }
            } else {
                result.put("content", "[binary file]");
                result.put("size", Files.size(target));
            }

            return Result.success(result);
        } catch (Exception e) {
            log.warn("File content read failed: {}", e.getMessage());
            return Result.error("Failed to read file: " + e.getMessage());
        }
    }

    /**
     * GET /file/status — 获取 git 变更状态，对齐 TS file.status。
     * 返回所有 modified/added/deleted 文件列表。
     */
    @GetMapping("/status")
    public Result<List<Map<String, Object>>> fileStatus(
            @RequestParam(required = false) String directory) {
        String cwd = resolveDirectory(directory);
        log.info("File status: cwd={}", cwd);

        List<Map<String, Object>> statusList = new ArrayList<>();
        try {
            List<String> lines = Vcs.status(cwd);
            if (lines != null) {
                for (String line : lines) {
                    if (line.isEmpty()) continue;
                    // porcelain format: "XY filename"
                    String statusCode = line.substring(0, 2).strip();
                    String filePath = line.substring(3);
                    statusList.add(Map.of(
                            "path", (Object) filePath,
                            "status", statusCode,
                            "added", statusCode.contains("A") ? 1 : 0,
                            "removed", statusCode.contains("D") ? 1 : 0,
                            "modified", statusCode.contains("M") ? 1 : 0
                    ));
                }
            }
        } catch (Exception e) {
            log.warn("File status failed: {}", e.getMessage());
        }

        return Result.success(statusList);
    }

    // 解析请求目录，缺省时使用实例工作目录
    private String resolveDirectory(String directory) {
        if (directory != null && !directory.isBlank()) return directory.trim();
        return Instance.directory();
    }
}