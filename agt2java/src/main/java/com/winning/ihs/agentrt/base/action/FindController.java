package com.winning.ihs.agentrt.base.action;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.model.Result;
import com.winning.ihs.agentrt.core.project.Instance;
import com.winning.ihs.agentrt.core.project.Vcs;
import org.springframework.web.bind.annotation.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;

/**
 * Find 路由 — 对齐 TS apihub segment: find。
 *
 * TS apihub 对应:
 * - find.text   → GET /find?pattern=       ✅
 * - find.files  → GET /find/file?query=     ✅
 * - find.symbols → GET /find/symbol?query=  ✅ (占位空数组)
 */
@RestController
@RequestMapping("/find")
public class FindController {
    /** 服务端统一日志记录器 */
    private static final Logger log =
            LoggerFactory.getLogger(FindController.class);

    /**
     * GET /find — 搜索文本，对齐 TS find.text。
     * 调用 ripgrep (通过 GrepTool 或 Vcs.runGit grep) 搜索 pattern。
     */
    @GetMapping
    public Result<List<Map<String, Object>>> findText(
            @RequestParam String pattern,
            @RequestParam(required = false) String directory) {
        String cwd = resolveDirectory(directory);
        log.info("Find text: pattern={}, cwd={}", pattern, cwd);

        List<Map<String, Object>> matches = new ArrayList<>();
        try {
            List<String> lines = Vcs.runGit(cwd, List.of("grep", "-n", "--no-color", "-I", pattern));
            if (lines != null) {
                for (String line : lines) {
                    if (line.isEmpty() || line.startsWith("fatal:")) continue;
                    // git grep -n 格式: "file:line_number:matched_text"
                    int firstColon = line.indexOf(':');
                    int secondColon = line.indexOf(':', firstColon + 1);
                    if (firstColon > 0 && secondColon > firstColon) {
                        String filePath = line.substring(0, firstColon);
                        int lineNumber = Integer.parseInt(line.substring(firstColon + 1, secondColon));
                        String text = line.substring(secondColon + 1);
                        matches.add(Map.of("path", (Object) filePath,
                                "lineNumber", lineNumber,
                                "line", text));
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Find text failed: {}", e.getMessage());
        }

        return Result.success(matches);
    }

    /**
     * GET /find/file — 搜索文件名，对齐 TS find.files。
     * 使用 java.nio.file.Files.walkFileTree 模糊匹配文件名。
     */
    @GetMapping("/file")
    public Result<List<String>> findFiles(
            @RequestParam String query,
            @RequestParam(required = false) String dirs,
            @RequestParam(required = false) String type,
            @RequestParam(required = false, defaultValue = "20") int limit,
            @RequestParam(required = false) String directory) {
        String cwd = resolveDirectory(directory);
        log.info("Find file: query={}, cwd={}, type={}, limit={}", query, cwd, type, limit);

        List<String> resultPaths = new ArrayList<>();
        try {
            Path start = Path.of(cwd);
            if (!Files.exists(start)) {
                return Result.success(resultPaths);
            }

            boolean includeDirs = dirs == null || "true".equals(dirs);
            boolean onlyFiles = "file".equals(type);
            boolean onlyDirs = "directory".equals(type);

            Files.walkFileTree(start, new SimpleFileVisitor(limit, query, includeDirs, onlyFiles, onlyDirs, resultPaths));
        } catch (Exception e) {
            log.warn("Find file failed: {}", e.getMessage());
        }

        if (resultPaths.size() > limit) {
            resultPaths = resultPaths.subList(0, limit);
        }
        return Result.success(resultPaths);
    }

    /**
     * GET /find/symbol — 搜索符号，对齐 TS find.symbols。
     * 占位实现，返回空数组（LSP 集成待后续 Batch）。
     */
    @GetMapping("/symbol")
    public Result<List<Object>> findSymbols(@RequestParam String query) {
        // 对齐 TS: LSP 符号搜索当前返回空数组占位
        return Result.success(List.of());
    }

    // 解析搜索目录，缺省时使用实例工作目录
    private String resolveDirectory(String directory) {
        if (directory != null && !directory.isBlank()) return directory.trim();
        return Instance.directory();
    }

    /**
     * 简化的文件树遍历器，按文件名模糊匹配。
     */
    static class SimpleFileVisitor extends java.nio.file.SimpleFileVisitor<Path> {
        /** 最大搜索深度 */
        private final int maxDepth;
        /** 搜索关键词（已转小写） */
        private final String query;
        /** 是否包含目录匹配 */
        private final boolean includeDirs;
        /** 是否仅匹配文件 */
        private final boolean onlyFiles;
        /** 是否仅匹配目录 */
        private final boolean onlyDirs;
        /** 搜索结果路径列表 */
        private final List<String> results;
        /** 已遍历节点计数 */
        private int visited = 0;

        SimpleFileVisitor(int limit, String query, boolean includeDirs, boolean onlyFiles, boolean onlyDirs, List<String> results) {
            this.maxDepth = limit;
            this.query = query.toLowerCase();
            this.includeDirs = includeDirs;
            this.onlyFiles = onlyFiles;
            this.onlyDirs = onlyDirs;
            this.results = results;
        }

        @Override
        public java.nio.file.FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
            visited++;
            if (visited > 500) return java.nio.file.FileVisitResult.TERMINATE;

            // 跳过隐藏和常见忽略目录
            String name = dir.getFileName().toString();
            if (name.startsWith(".") || name.equals("node_modules") || name.equals("target") || name.equals("__pycache__")) {
                return java.nio.file.FileVisitResult.SKIP_SUBTREE;
            }

            if (includeDirs && !onlyFiles) {
                if (name.toLowerCase().contains(query) && results.size() < maxDepth) {
                    results.add(dir.toString());
                }
            }
            return java.nio.file.FileVisitResult.CONTINUE;
        }

        @Override
        public java.nio.file.FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
            if (onlyDirs) return java.nio.file.FileVisitResult.CONTINUE;

            String name = file.getFileName().toString();
            if (name.toLowerCase().contains(query) && results.size() < maxDepth) {
                results.add(file.toString());
            }
            if (results.size() >= maxDepth) return java.nio.file.FileVisitResult.TERMINATE;
            return java.nio.file.FileVisitResult.CONTINUE;
        }
    }
}