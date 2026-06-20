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
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Text search in files tool — mirrors TS grep.ts behavior.
 */
public class GrepTool extends FsTool {

    private static final String PROMPT_EN =
            "- Fast content search tool that works with any codebase size\n" +
            "- Searches file contents using regular expressions\n" +
            "- Supports full regex syntax (eg. \"log.*Error\", \"function\\s+\\w+\", etc.)\n" +
            "- Filter files by pattern with the include parameter (eg. \"*.js\", \"*.{ts,tsx}\")\n" +
            "- Returns file paths and line numbers with at least one match sorted by modification time\n" +
            "- Use this tool when you need to find files containing specific patterns\n" +
            "- Do not assume shell search commands such as `rg` are installed; prefer this tool and Glob for code search\n" +
            "- When you are doing an open-ended search that may require multiple rounds of globbing and grepping, use the Task tool instead";

    private static final String PROMPT_ZH =
            "- 快速内容搜索工具，适用于任何规模的代码库\n" +
            "- 使用正则表达式搜索文件内容\n" +
            "- 支持完整正则语法（如 \"log.*Error\"、\"function\\s+\\w+\" 等）\n" +
            "- 使用 include 参数按模式过滤文件（如 \"*.js\"、\"*.{ts,tsx}\"）\n" +
            "- 返回至少有一个匹配的文件路径和行号，按修改时间排序\n" +
            "- 当你需要查找包含特定模式的文件时使用此工具\n" +
            "- 不要假设 shell 搜索命令（如 `rg`）一定已安装；代码搜索优先使用本工具和 Glob\n" +
            "- 当你进行开放式搜索（可能需要多轮 glob 和 grep）时，请使用 Task 工具";

    @Deprecated
    public static String prompt() {
        return legacyPrompt(PROMPT_EN, PROMPT_ZH);
    }


    @Override
    public ToolInfo info() {
        return define();
    }


    private static final int RESULT_LIMIT = 100;
    private static final int MAX_LINE_LENGTH = 2000;

    public GrepTool() { INSTANCE = this; }
    public static volatile GrepTool INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(GrepTool.class);
    @Tool(name = "grep", description = "Search for a text pattern in files using regex")
    public Map<String, Object> grep(
            @ToolParam(description = "Regex pattern to search for") String pattern,
            @ToolParam(description = "File path or directory to search in, defaults to current directory", required = false) String path,
            @ToolParam(description = "File glob filter (e.g. *.java), defaults to all files", required = false) String include) {
        log.info("=== Tool call: grep === pattern={}, path={}, include={}", pattern, path, include);
        if (pattern == null || pattern.isBlank()) {
            return Map.of("error", "Pattern is required");
        }
        Pattern regex;
        try {
            regex = Pattern.compile(pattern);
        } catch (java.util.regex.PatternSyntaxException e) {
            return Map.of("error", "Invalid regex pattern: " + e.getMessage());
        }
        PathMatcher globMatcher;
        try {
            globMatcher = include != null
                    ? FileSystems.getDefault().getPathMatcher("glob:" + include)
                    : null;
        } catch (Exception e) {
            return Map.of("error", "Invalid include glob: " + e.getMessage());
        }
        try {
            Path searchPath;
            try {
                searchPath = DgSpaceFsPathHelper.resolveReadRoot(path).toAbsolutePath();
            } catch (DgSpacePathGuard.ForbiddenPathException e) {
                return Map.of("error", DgSpaceFsPathHelper.readPathError(e));
            }

            List<Match> allMatches = new ArrayList<>();
            boolean partial = false;
            boolean walkTruncated = false;

            Path materialsRoot = RequestCtx.currentMaterialsRoot();
            if (Files.isDirectory(searchPath)) {
                int filesScanned = 0;
                try (var stream = Files.walk(searchPath)) {
                    for (Path p : (Iterable<Path>) stream::iterator) {
                        if (!Files.isRegularFile(p)) {
                            continue;
                        }
                        filesScanned++;
                        if (filesScanned > FsToolLimits.maxWalkFiles()) {
                            walkTruncated = true;
                            partial = true;
                            break;
                        }
                        if (!DgSpacePathGuard.isVisibleListingEntry(searchPath, p, materialsRoot)) {
                            continue;
                        }
                        if (!matchesInclude(globMatcher, searchPath.relativize(p))) {
                            continue;
                        }
                        try {
                            if (!searchInFile(p, regex, allMatches)) {
                                partial = true;
                            }
                        } catch (IOException ignored) {
                            partial = true;
                        }
                    }
                }
            } else if (Files.isRegularFile(searchPath)) {
                try {
                    if (!searchInFile(searchPath, regex, allMatches)) {
                        partial = true;
                    }
                } catch (IOException ignored) {
                    partial = true;
                }
            }

            if (allMatches.isEmpty()) {
                return Map.of(
                        "title", pattern,
                        "output", "No files found",
                        "metadata", Map.of("matches", 0, "truncated", false)
                );
            }

            Map<String, Long> fileMtimes = new HashMap<>();
            for (Match m : allMatches) {
                fileMtimes.computeIfAbsent(m.file, f -> {
                    try {
                        return Files.getLastModifiedTime(Path.of(f)).toMillis();
                    } catch (IOException e) {
                        return 0L;
                    }
                });
            }

            allMatches.sort(Comparator.<Match, Long>comparing(m -> fileMtimes.getOrDefault(m.file, 0L)).reversed());

            boolean truncated = allMatches.size() > RESULT_LIMIT;
            List<Match> finalMatches = truncated ? allMatches.subList(0, RESULT_LIMIT) : allMatches;

            int total = allMatches.size();
            StringBuilder output = new StringBuilder();
            output.append("Found ").append(total).append(" matches");
            if (truncated) {
                output.append(" (showing first ").append(RESULT_LIMIT).append(")");
            }

            String currentFile = "";
            for (Match match : finalMatches) {
                if (!currentFile.equals(match.file)) {
                    if (!currentFile.isEmpty()) output.append("\n");
                    currentFile = match.file;
                    output.append("\n").append(match.file).append(":");
                }
                String text = match.content.length() > MAX_LINE_LENGTH
                        ? match.content.substring(0, MAX_LINE_LENGTH) + "..."
                        : match.content;
                output.append("\n  Line ").append(match.line).append(": ").append(text);
            }

            if (truncated) {
                output.append("\n\n(Results truncated: showing ").append(RESULT_LIMIT)
                      .append(" of ").append(total).append(" matches (").append(total - RESULT_LIMIT)
                      .append(" hidden). Consider using a more specific path or pattern.)");
            }
            if (partial) {
                output.append("\n\n(Some paths were inaccessible and skipped)");
            }
            if (walkTruncated) {
                output.append("\n\n(Scan stopped after ").append(FsToolLimits.maxWalkFiles())
                        .append(" files; narrow the path or pattern.)");
            }

            return Map.of(
                    "title", pattern,
                    "output", output.toString(),
                    "metadata", Map.of(
                            "matches", total,
                            "truncated", truncated,
                            "walkTruncated", walkTruncated)
            );
        } catch (IOException e) {
            log.error("grep error: {}", e.getMessage());
            return Map.of("error", "Failed to grep: " + e.getMessage());
        }
    }

    private boolean matchesInclude(PathMatcher globMatcher, Path relativePath) {
        if (globMatcher == null) {
            return true;
        }
        return globMatcher.matches(relativePath)
                || (relativePath.getFileName() != null && globMatcher.matches(relativePath.getFileName()));
    }

    /** @return false if file was skipped (too large), true if searched */
    private boolean searchInFile(Path file, Pattern regex, List<Match> results) throws IOException {
        if (Files.size(file) > FsToolLimits.MAX_GREP_FILE_BYTES) {
            return false;
        }
        List<String> lines = Files.readAllLines(file);
        String absPath = file.toAbsolutePath().toString();
        for (int i = 0; i < lines.size(); i++) {
            if (regex.matcher(lines.get(i)).find()) {
                results.add(new Match(absPath, i + 1, lines.get(i)));
            }
        }
        return true;
    }

    private record Match(String file, int line, String content) {}

    /**
     * ToolDef.define() — returns ToolDef.Info with JSON Schema for parameters.
     */
    public static ToolInfo define() {
        return ToolDefintion.define(
                "grep",
                "Search for a text pattern in files using regex",
                """
                {
                  "type": "object",
                  "properties": {
                    "pattern": { "type": "string", "description": "Regex pattern to search for" },
                    "path": { "type": "string", "description": "File path or directory to search in, defaults to current directory", "default": "." },
                    "include": { "type": "string", "description": "File glob filter (e.g. *.java), defaults to all files" }
                  },
                  "required": ["pattern"]
                }
                """,
                PROMPT_EN,
                PROMPT_ZH);
    }
}
