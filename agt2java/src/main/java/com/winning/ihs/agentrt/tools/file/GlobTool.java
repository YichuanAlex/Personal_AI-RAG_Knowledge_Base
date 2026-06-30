package com.winning.ihs.agentrt.tools.file;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import com.winning.ihs.agentrt.tools.base.ToolDefintion;
import com.winning.ihs.agentrt.tools.base.ToolInfo;
import org.springframework.ai.tool.annotation.Tool;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.gurad.DgSpacePathGuard;
import com.winning.ihs.agentrt.chat.loop.MainLoopRunner;
import com.winning.ihs.agentrt.tools.base.ContextHolder;

import org.springframework.ai.tool.annotation.ToolParam;

import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * Glob 文件模式匹配工具 — 对齐 TS {@code GlobTool.ts}。
 * <p>
 * 主路径：shell out 到 ripgrep（{@code rg --files --glob}），享受并行 walk + .gitignore + SIMD。
 * fallback：rg 不可用时退化到 {@link Files#walkFileTree} 实现，已做隐藏目录级剪枝
 * （跳过 {@code .git/.hg/.svn/node_modules/.idea/.obsidian} 等噪声目录）。
 * <p>
 * 进程级隔离 + 60s 超时 + abort 中断，根治"大目录 walk 卡死整轮工具执行"问题。
 */
public class GlobTool extends FileTool {

    private static final String PROMPT_EN =
            "- Fast file pattern matching tool that works with any codebase size\n" +
            "- Supports glob patterns like \"**/*.js\" or \"src/**/*.ts\"\n" +
            "- Returns matching file paths sorted by modification time (max " + FsToolLimits.MAX_WALK_FILES + " files scanned per call)\n" +
            "- Use this tool when you need to find files by name patterns\n" +
            "- When you are doing an open-ended search that may require multiple rounds of globbing and grepping, use the Task tool instead\n" +
            "- You have the capability to call multiple tools in a single response. It is always better to speculatively perform multiple searches as a batch that are potentially useful.";

    private static final String PROMPT_ZH =
            "- 快速文件模式匹配工具，适用于任何规模的代码库\n" +
            "- 支持 glob 模式，如 \"**/*.js\" 或 \"src/**/*.ts\"\n" +
            "- 返回按修改时间排序的匹配文件路径\n" +
            "- 当你需要按名称模式查找文件时使用此工具\n" +
            "- 当你进行开放式搜索（可能需要多轮 glob 和 grep）时，请使用 Task 工具\n" +
            "- 你可以在单次响应中调用多个工具。批量执行可能有用的多个搜索始终是更好的选择。";

    @Deprecated
    public static String prompt() {
        return legacyPrompt(PROMPT_EN, PROMPT_ZH);
    }


    @Override
    public ToolInfo info() {
        return define();
    }


    private static final int RESULT_LIMIT = 100;
    private static final long TIMEOUT_MS = 60_000L;

    public GlobTool() { INSTANCE = this; }
    public static volatile GlobTool INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(GlobTool.class);

    @Tool(name = "glob", description = "Find files matching a glob pattern")
    public Map<String, Object> glob(
            @ToolParam(description = "Glob pattern to match (e.g. **/*.java)") String pattern,
            @ToolParam(description = "Base directory to search in, defaults to current working directory", required = false) String path) {
        log.info("=== Tool call: glob === pattern={}, path={}", pattern, path);
        if (pattern == null || pattern.isBlank()) {
            return Map.of("error", "Pattern is required");
        }
        Path baseDir;
        try {
            baseDir = FsPathHelper.resolveReadRoot(path).toAbsolutePath();
        } catch (DgSpacePathGuard.ForbiddenPathException e) {
            return Map.of("error", FsPathHelper.readPathError(e));
        }
        if (!Files.isDirectory(baseDir)) {
            return Map.of("error", "glob path must be a directory: " + baseDir);
        }
        PathMatcher matcher;
        try {
            matcher = FileSystems.getDefault().getPathMatcher("glob:" + pattern);
        } catch (Exception e) {
            return Map.of("error", "Invalid glob pattern: " + e.getMessage());
        }

        BooleanSupplier abortChecker = currentAbortChecker();
        List<Ripgrep.FileEntry> entries;
        boolean truncated = false;
        String truncatedReason = null;
        try {
            entries = Ripgrep.files(baseDir, pattern, RESULT_LIMIT + 1, TIMEOUT_MS, abortChecker);
            if (entries.size() > RESULT_LIMIT) {
                truncated = true;
                entries = entries.subList(0, RESULT_LIMIT);
            }
        } catch (RipgrepTimeoutException e) {
            log.warn("glob rg timed out, returning partial: {}", e.getMessage());
            entries = new ArrayList<>();
            for (String line : e.getPartialLines()) {
                String abs = baseDir.resolve(line).toAbsolutePath().normalize().toString();
                entries.add(new Ripgrep.FileEntry(abs, safeMtime(abs)));
            }
            truncated = true;
            truncatedReason = "(Scan timed out after " + TIMEOUT_MS / 1000 + "s; showing partial results.)";
        } catch (RipgrepUnavailableException e) {
            log.warn("glob rg unavailable, fallback to Files.walkFileTree: {}", e.getMessage());
            entries = globFallback(baseDir, matcher, abortChecker);
        }

        // path guard 二次过滤（rg 输出可能含 dgspace 禁入段，结果集已小，开销可忽略）
        Path materialsRoot = RequestCtx.currentMaterialsRoot();
        boolean fullAccess = FsPathHelper.currentCallerFullAccess();
        List<Ripgrep.FileEntry> visible = new ArrayList<>(entries.size());
        for (Ripgrep.FileEntry e : entries) {
            try {
                Path p = Path.of(e.absolutePath()).toAbsolutePath().normalize();
                if (DgSpacePathGuard.isVisibleListingEntry(baseDir, p, materialsRoot, fullAccess)) {
                    visible.add(e);
                }
            } catch (Exception ignored) {
            }
        }

        visible.sort(Comparator.<Ripgrep.FileEntry, Long>comparing(e -> e.mtimeMillis()).reversed());
        if (visible.size() > RESULT_LIMIT) {
            truncated = true;
            visible = visible.subList(0, RESULT_LIMIT);
        }

        String title = baseDir.getFileName() != null ? baseDir.getFileName().toString() : baseDir.toString();
        StringBuilder output = new StringBuilder();
        if (visible.isEmpty()) {
            output.append("No files found");
        } else {
            for (Ripgrep.FileEntry e : visible) {
                output.append(e.absolutePath()).append("\n");
            }
            if (truncated) {
                output.append("\n(Results are truncated: showing first ").append(RESULT_LIMIT)
                      .append(" results. Consider using a more specific path or pattern.)");
            }
            if (truncatedReason != null) {
                output.append("\n").append(truncatedReason);
            }
        }

        return Map.of(
                "title", title,
                "output", output.toString().trim(),
                "metadata", Map.of(
                        "count", visible.size(),
                        "truncated", truncated)
        );
    }

    /**
     * rg 不可用时的 fallback：{@code Files.walkFileTree} + 目录级剪枝。
     * <p>
     * 跳过 {@code .git/.hg/.svn/node_modules/.idea/.obsidian/.vscode} 等噪声目录，
     * 避免对大工作区的全盘 walk 慢执行。结果上限 {@link #RESULT_LIMIT}。
     */
    private List<Ripgrep.FileEntry> globFallback(Path baseDir, PathMatcher matcher, BooleanSupplier abortChecker) {
        List<Ripgrep.FileEntry> entries = new ArrayList<>();
        try {
            Files.walkFileTree(baseDir, new SimpleFileVisitor<>() {
                int scanned = 0;

                @Override
                public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                    if (dir.equals(baseDir)) return FileVisitResult.CONTINUE;
                    String name = dir.getFileName() != null ? dir.getFileName().toString() : "";
                    if (shouldSkipDirectory(name)) return FileVisitResult.SKIP_SUBTREE;
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                    if (abortChecker != null && abortChecker.getAsBoolean()) {
                        return FileVisitResult.TERMINATE;
                    }
                    if (++scanned > FsToolLimits.maxWalkFiles()) {
                        return FileVisitResult.TERMINATE;
                    }
                    if (!Files.isRegularFile(file)) return FileVisitResult.CONTINUE;
                    Path materialsRoot = RequestCtx.currentMaterialsRoot();
                    if (!DgSpacePathGuard.isVisibleListingEntry(baseDir, file, materialsRoot,
                            FsPathHelper.currentCallerFullAccess())) {
                        return FileVisitResult.CONTINUE;
                    }
                    if (matcher.matches(baseDir.relativize(file))) {
                        entries.add(new Ripgrep.FileEntry(file.toAbsolutePath().toString(), attrs.lastModifiedTime().toMillis()));
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path file, IOException exc) {
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            log.error("glob fallback walk error: {}", e.getMessage());
        }
        return entries;
    }

    /** fallback 时跳过的目录名（含隐藏目录与常见依赖目录）。 */
    static boolean shouldSkipDirectory(String name) {
        if (name == null || name.isEmpty()) return false;
        if (name.startsWith(".")) {
            // .  ..  以及所有隐藏目录（.git/.idea/.obsidian/.vscode/.workbuddy 等）一律跳过
            return name.length() > 1;
        }
        return "node_modules".equals(name) || "bower_components".equals(name)
                || "__pycache__".equals(name) || "target".equals(name) || "build".equals(name)
                || "dist".equals(name);
    }

    private static long safeMtime(String absPath) {
        try {
            return Files.getLastModifiedTime(Path.of(absPath)).toMillis();
        } catch (Exception e) {
            return 0L;
        }
    }

    /** 从 ContextHolder 拿 sessionId 构造 abortChecker；无 sessionId 时返回 null（不可中断）。 */
    static BooleanSupplier currentAbortChecker() {
        String sid = ContextHolder.getSessionID();
        if (sid == null || sid.isBlank()) {
            return null;
        }
        return () -> MainLoopRunner.isAbortRequested(sid);
    }



    /**
     * ToolDef.define() — returns ToolDef.Info with JSON Schema for parameters.
     */
    public static ToolInfo define() {
        return ToolDefintion.define(
                "glob",
                "Find files matching a glob pattern",
                """
                {
                  "type": "object",
                  "properties": {
                    "pattern": { "type": "string", "description": "Glob pattern to match (e.g. **/*.java)" },
                    "path": { "type": "string", "description": "Base directory to search in, defaults to current working directory", "default": "." }
                  },
                  "required": ["pattern"]
                }
                """,
                PROMPT_EN,
                PROMPT_ZH);
    }

}
