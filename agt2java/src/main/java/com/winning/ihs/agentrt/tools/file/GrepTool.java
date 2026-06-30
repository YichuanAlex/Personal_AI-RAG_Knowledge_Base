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

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;

/**
 * 文件内容搜索工具 — 对齐 TS {@code GrepTool.ts}。
 * <p>
 * 主路径：shell out 到 ripgrep（{@code rg -nH --field-match-separator}），享受 SIMD regex + 并行 walk。
 * fallback：rg 不可用时退化到 {@link Files#walkFileTree} + {@link java.util.regex} 实现，
 * 已修两处历史问题：① {@code include} 多扩展名（{@code *.md,*.txt,*.csv}）拆成多 matcher 任一命中；
 * ② 目录级剪枝跳过 {@code .git/node_modules/.idea/.obsidian} 等噪声目录。
 * <p>
 * include 透传给 rg 时由 {@link Ripgrep#normalizeIncludeGlob} 规范化为 brace 形式，
 * 顺带修了 rg 不支持逗号多模式的历史 bug。
 */
public class GrepTool extends FileTool {

    private static final String PROMPT_EN =
            "- Fast content search tool that works with any codebase size\n" +
            "- Searches file contents using regular expressions\n" +
            "- Supports full regex syntax (eg. \"log.*Error\", \"function\\s+\\w+\")\n" +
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
    private static final long TIMEOUT_MS = 60_000L;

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

        Path searchPath;
        try {
            searchPath = FsPathHelper.resolveReadRoot(path).toAbsolutePath();
        } catch (DgSpacePathGuard.ForbiddenPathException e) {
            return Map.of("error", FsPathHelper.readPathError(e));
        }

        BooleanSupplier abortChecker = GlobTool.currentAbortChecker();
        String normalizedInclude = Ripgrep.normalizeIncludeGlob(include);

        List<Match> matches;
        boolean truncated = false;
        String partialNotice = null;
        if (Files.isDirectory(searchPath)) {
            try {
                List<Ripgrep.Match> rgMatches = Ripgrep.grep(searchPath, pattern, normalizedInclude,
                        RESULT_LIMIT + 1, TIMEOUT_MS, abortChecker);
                matches = new ArrayList<>(rgMatches.size());
                for (Ripgrep.Match m : rgMatches) {
                    matches.add(new Match(m.absolutePath(), m.line(), m.text()));
                }
                if (matches.size() > RESULT_LIMIT) {
                    truncated = true;
                    matches = matches.subList(0, RESULT_LIMIT);
                }
            } catch (RipgrepTimeoutException e) {
                log.warn("grep rg timed out, returning partial: {}", e.getMessage());
                matches = new ArrayList<>();
                for (String line : e.getPartialLines()) {
                    Ripgrep.Match m = Ripgrep.parseMatchLine(searchPath, line);
                    if (m != null) matches.add(new Match(m.absolutePath(), m.line(), m.text()));
                }
                truncated = true;
                partialNotice = "(Search timed out after " + TIMEOUT_MS / 1000 + "s; showing partial results.)";
            } catch (RipgrepUnavailableException e) {
                log.warn("grep rg unavailable, fallback to Files.walkFileTree: {}", e.getMessage());
                matches = grepFallback(searchPath, regex, include, abortChecker);
                if (matches.size() > RESULT_LIMIT) {
                    truncated = true;
                    matches = matches.subList(0, RESULT_LIMIT);
                }
            }
        } else if (Files.isRegularFile(searchPath)) {
            matches = new ArrayList<>();
            try (BufferedReader reader = Files.newBufferedReader(searchPath)) {
                String line;
                int lineNo = 0;
                while ((line = reader.readLine()) != null) {
                    lineNo++;
                    if (regex.matcher(line).find()) {
                        matches.add(new Match(searchPath.toAbsolutePath().toString(), lineNo, line));
                    }
                }
            } catch (IOException ignored) {
            }
        } else {
            return Map.of("error", "Path not found: " + searchPath);
        }

        if (matches.isEmpty()) {
            return Map.of(
                    "title", pattern,
                    "output", "No files found",
                    "metadata", Map.of("matches", 0, "truncated", false)
            );
        }

        // 按文件 mtime 倒序聚合（同文件保持行号顺序）
        Map<String, Long> fileMtimes = new HashMap<>();
        for (Match m : matches) {
            fileMtimes.computeIfAbsent(m.file, GrepTool::safeMtime);
        }
        matches.sort(Comparator.<Match, Long>comparing(m -> fileMtimes.getOrDefault(m.file, 0L)).reversed()
                .thenComparingInt(m -> m.line));

        int total = matches.size();
        StringBuilder output = new StringBuilder();
        output.append("Found ").append(total).append(" matches");
        if (truncated) {
            output.append(" (showing first ").append(RESULT_LIMIT).append(")");
        }

        String currentFile = "";
        for (Match match : matches) {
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
        if (partialNotice != null) {
            output.append("\n\n").append(partialNotice);
        }

        return Map.of(
                "title", pattern,
                "output", output.toString(),
                "metadata", Map.of(
                        "matches", total,
                        "truncated", truncated)
        );
    }

    /**
     * rg 不可用时的 fallback：walkFileTree + 目录剪枝 + 多 matcher include。
     */
    private List<Match> grepFallback(Path searchPath, Pattern regex, String include, BooleanSupplier abortChecker) {
        List<PathMatcher> includeMatchers = parseIncludeMatchers(include);
        List<Match> allMatches = new ArrayList<>();
        try {
            Files.walkFileTree(searchPath, new SimpleFileVisitor<>() {
                int scanned = 0;

                @Override
                public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                    if (dir.equals(searchPath)) return FileVisitResult.CONTINUE;
                    String name = dir.getFileName() != null ? dir.getFileName().toString() : "";
                    if (GlobTool.shouldSkipDirectory(name)) return FileVisitResult.SKIP_SUBTREE;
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
                    if (!DgSpacePathGuard.isVisibleListingEntry(searchPath, file, materialsRoot,
                            FsPathHelper.currentCallerFullAccess())) {
                        return FileVisitResult.CONTINUE;
                    }
                    if (!matchesAnyInclude(searchPath.relativize(file), includeMatchers)) {
                        return FileVisitResult.CONTINUE;
                    }
                    try {
                        searchInFile(file, regex, allMatches);
                    } catch (IOException ignored) {
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path file, IOException exc) {
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            log.error("grep fallback walk error: {}", e.getMessage());
        }
        return allMatches;
    }

    /**
     * 把 include 字符串解析为多个 PathMatcher — 修历史 bug：
     * 原 {@code *.md,*.txt,*.csv} 被 PathMatcher 当字面量几乎 0 命中；此处按逗号拆分，
     * 任一 matcher 命中即通过。已是 brace 或单扩展名则单 matcher。
     */
    private static List<PathMatcher> parseIncludeMatchers(String include) {
        if (include == null || include.isBlank()) {
            return List.of();
        }
        List<PathMatcher> matchers = new ArrayList<>();
        for (String part : include.split(",")) {
            String p = part.trim();
            if (p.isEmpty()) continue;
            try {
                matchers.add(FileSystems.getDefault().getPathMatcher("glob:" + p));
            } catch (Exception ignored) {
            }
        }
        return matchers;
    }

    private static boolean matchesAnyInclude(Path relativePath, List<PathMatcher> matchers) {
        if (matchers.isEmpty()) return true;
        for (PathMatcher m : matchers) {
            if (m.matches(relativePath)
                    || (relativePath.getFileName() != null && m.matches(relativePath.getFileName()))) {
                return true;
            }
        }
        return false;
    }

    private static void searchInFile(Path file, Pattern regex, List<Match> results) throws IOException {
        if (Files.size(file) > FsToolLimits.MAX_GREP_FILE_BYTES) {
            return;
        }
        List<String> lines = Files.readAllLines(file);
        String absPath = file.toAbsolutePath().toString();
        for (int i = 0; i < lines.size(); i++) {
            if (regex.matcher(lines.get(i)).find()) {
                results.add(new Match(absPath, i + 1, lines.get(i)));
            }
        }
    }

    private static long safeMtime(String absPath) {
        try {
            return Files.getLastModifiedTime(Path.of(absPath)).toMillis();
        } catch (IOException e) {
            return 0L;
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
