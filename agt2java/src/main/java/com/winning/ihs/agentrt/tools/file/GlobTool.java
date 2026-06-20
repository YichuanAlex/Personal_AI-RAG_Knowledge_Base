package com.winning.ihs.agentrt.tools.file;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import com.winning.ihs.agentrt.tools.base.ToolDefintion;
import com.winning.ihs.agentrt.tools.base.ToolInfo;
import org.springframework.ai.tool.annotation.Tool;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.gurad.DgSpacePathGuard;

import org.springframework.ai.tool.annotation.ToolParam;

import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Glob pattern file search tool — mirrors TS glob.ts behavior.
 */
public class GlobTool extends FsTool {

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
        try {
            Path baseDir;
            try {
                baseDir = DgSpaceFsPathHelper.resolveReadRoot(path).toAbsolutePath();
            } catch (DgSpacePathGuard.ForbiddenPathException e) {
                return Map.of("error", DgSpaceFsPathHelper.readPathError(e));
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
            List<FileEntry> entries = new ArrayList<>();
            boolean walkTruncated = false;

            Path materialsRoot = RequestCtx.currentMaterialsRoot();
            int filesScanned = 0;
            try (var stream = Files.walk(baseDir)) {
                for (Path p : (Iterable<Path>) stream::iterator) {
                    if (!Files.isRegularFile(p)) {
                        continue;
                    }
                    filesScanned++;
                    if (filesScanned > FsToolLimits.maxWalkFiles()) {
                        walkTruncated = true;
                        break;
                    }
                    if (!DgSpacePathGuard.isVisibleListingEntry(baseDir, p, materialsRoot)) {
                        continue;
                    }
                    if (!matcher.matches(baseDir.relativize(p))) {
                        continue;
                    }
                    try {
                        FileTime mtime = Files.getLastModifiedTime(p);
                        entries.add(new FileEntry(p.toAbsolutePath().toString(), mtime.toMillis()));
                    } catch (IOException ignored) {
                        entries.add(new FileEntry(p.toAbsolutePath().toString(), 0));
                    }
                }
            }

            boolean truncated = entries.size() > RESULT_LIMIT;
            entries.sort(Comparator.<FileEntry, Long>comparing(e -> e.mtime).reversed());
            List<FileEntry> displayEntries = truncated ? entries.subList(0, RESULT_LIMIT) : entries;

            String title = baseDir.getFileName() != null ? baseDir.getFileName().toString() : baseDir.toString();
            StringBuilder output = new StringBuilder();
            if (displayEntries.isEmpty()) {
                output.append("No files found");
            } else {
                for (FileEntry e : displayEntries) {
                    output.append(e.path).append("\n");
                }
                if (truncated) {
                    output.append("\n(Results are truncated: showing first ").append(RESULT_LIMIT)
                          .append(" results. Consider using a more specific path or pattern.)");
                }
                if (walkTruncated) {
                    output.append("\n(Scan stopped after ").append(FsToolLimits.maxWalkFiles())
                          .append(" files; narrow the path or pattern.)");
                }
            }

            return Map.of(
                    "title", title,
                    "output", output.toString().trim(),
                    "metadata", Map.of(
                            "count", displayEntries.size(),
                            "truncated", truncated,
                            "walkTruncated", walkTruncated)
            );
        } catch (IOException e) {
            log.error("glob error: {}", e.getMessage());
            return Map.of("error", "Failed to glob: " + e.getMessage());
        }
    }

    private record FileEntry(String path, long mtime) {}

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
