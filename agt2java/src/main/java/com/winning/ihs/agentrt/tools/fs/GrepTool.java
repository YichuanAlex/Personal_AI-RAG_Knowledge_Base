package com.winning.ihs.agentrt.tools.fs;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import com.winning.ihs.agentrt.tools.base.ToolDefintion;
import com.winning.ihs.agentrt.tools.base.ToolInfo;
import org.springframework.ai.tool.annotation.Tool;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.digitalspace.DigitalSpacePathGuard;

import com.winning.ihs.agentrt.core.project.Instance;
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
public class GrepTool {

    private static final String PROMPT_EN =
            "- Fast content search tool that works with any codebase size\n" +
            "- Searches file contents using regular expressions\n" +
            "- Supports full regex syntax (eg. \"log.*Error\", \"function\\s+\\w+\", etc.)\n" +
            "- Filter files by pattern with the include parameter (eg. \"*.js\", \"*.{ts,tsx}\")\n" +
            "- Returns file paths and line numbers with at least one match sorted by modification time\n" +
            "- Use this tool when you need to find files containing specific patterns\n" +
            "- If you need to identify/count the number of matches within files, use the Bash tool with `rg` (ripgrep) directly. Do NOT use `grep`.\n" +
            "- When you are doing an open-ended search that may require multiple rounds of globbing and grepping, use the Task tool instead";

    private static final String PROMPT_ZH =
            "- 快速内容搜索工具，适用于任何规模的代码库\n" +
            "- 使用正则表达式搜索文件内容\n" +
            "- 支持完整正则语法（如 \"log.*Error\"、\"function\\s+\\w+\" 等）\n" +
            "- 使用 include 参数按模式过滤文件（如 \"*.js\"、\"*.{ts,tsx}\"）\n" +
            "- 返回至少有一个匹配的文件路径和行号，按修改时间排序\n" +
            "- 当你需要查找包含特定模式的文件时使用此工具\n" +
            "- 如果需要识别/计算文件中的匹配数量，请直接使用 Bash 工具的 `rg`（ripgrep）。不要使用 `grep`。\n" +
            "- 当你进行开放式搜索（可能需要多轮 glob 和 grep）时，请使用 Task 工具";

    /** 根据语言配置返回提示词 */
    public static String prompt() {
        return "zh".equals(AgentRTProp.INSTANCE.getLanguage()) ? PROMPT_ZH : PROMPT_EN;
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
        try {
            Pattern regex = Pattern.compile(pattern);
            Path searchPath;
            try {
                searchPath = DigitalSpaceFsPathHelper.resolveReadRoot(path).toAbsolutePath();
            } catch (DigitalSpacePathGuard.ForbiddenPathException e) {
                return Map.of("error", DigitalSpaceFsPathHelper.readPathError(e));
            }

            PathMatcher globMatcher = include != null
                    ? FileSystems.getDefault().getPathMatcher("glob:" + include)
                    : null;

            List<Match> allMatches = new ArrayList<>();
            boolean partial = false;

            Path materialsRoot = RequestCtx.currentMaterialsRoot();
            if (Files.isDirectory(searchPath)) {
                try (var stream = Files.walk(searchPath)) {
                    var files = stream.filter(Files::isRegularFile)
                            .filter(p -> materialsRoot == null
                                    || DigitalSpacePathGuard.isVisibleUnderMaterialsRoot(materialsRoot, p))
                            .filter(p -> globMatcher == null || globMatcher.matches(searchPath.relativize(p)))
                            .toList();
                    for (Path file : files) {
                        try {
                            searchInFile(file, regex, allMatches);
                        } catch (IOException ignored) {
                            partial = true;
                        }
                    }
                }
            } else if (Files.isRegularFile(searchPath)) {
                try {
                    searchInFile(searchPath, regex, allMatches);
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

            return Map.of(
                    "title", pattern,
                    "output", output.toString(),
                    "metadata", Map.of("matches", total, "truncated", truncated)
            );
        } catch (IOException e) {
            log.error("grep error: {}", e.getMessage());
            return Map.of("error", "Failed to grep: " + e.getMessage());
        }
    }

    private void searchInFile(Path file, Pattern regex, List<Match> results) throws IOException {
        List<String> lines = Files.readAllLines(file);
        String absPath = file.toAbsolutePath().toString();
        for (int i = 0; i < lines.size(); i++) {
            if (regex.matcher(lines.get(i)).find()) {
                results.add(new Match(absPath, i + 1, lines.get(i)));
            }
        }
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
