package com.winning.ihs.agentrt.tools.fs;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import com.winning.ihs.agentrt.tools.base.ToolDefintion;
import com.winning.ihs.agentrt.tools.base.ToolInfo;
import org.springframework.ai.tool.annotation.Tool;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.digitalspace.DigitalSpacePathGuard;
import com.winning.ihs.agentrt.core.storage.RunDirResolver;

import com.winning.ihs.agentrt.core.project.Instance;
import org.springframework.ai.tool.annotation.ToolParam;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * List directory contents tool — uses Files.list.
 */
public class ListTool {

    private static final String PROMPT_EN =
            "Lists files and directories in a given path. The path parameter must be absolute; omit it to use the current workspace directory. " +
            "You can optionally provide an array of glob patterns to ignore with the ignore parameter. " +
            "You should generally prefer the Glob and Grep tools, if you know which directories to search.";

    private static final String PROMPT_ZH =
            "列出给定路径下的文件和目录。path 参数必须是绝对路径；省略时使用当前工作目录。 " +
            "可以通过 ignore 参数提供要忽略的 glob 模式数组。 " +
            "如果你知道要搜索的目录，通常应优先使用 Glob 和 Grep 工具。";

    /** 根据语言配置返回提示词 */
    public static String prompt() {
        return "zh".equals(AgentRTProp.INSTANCE.getLanguage()) ? PROMPT_ZH : PROMPT_EN;
    }

    public ListTool() { INSTANCE = this; }
    public static volatile ListTool INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(ListTool.class);
    private static volatile List<String> cachedIgnorePatterns;

    private static List<String> ignorePatterns() {
        if (cachedIgnorePatterns != null) return cachedIgnorePatterns;
        List<String> base = List.of(
                "node_modules/",
                "__pycache__/",
                ".git/",
                "dist/",
                "build/",
                "target/",
                "vendor/",
                "bin/",
                "obj/",
                ".idea/",
                ".vscode/",
                ".zig-cache/",
                "zig-out",
                ".coverage",
                "coverage/",
                "vendor/",
                "tmp/",
                "temp/",
                ".cache/",
                "cache/",
                ".venv/",
                "venv/",
                "env/"
        );
        String runDir = RunDirResolver.rootDirName(AgentRTProp.INSTANCE) + "/";
        List<String> patterns = new java.util.ArrayList<>(base);
        patterns.add(runDir);
        cachedIgnorePatterns = List.copyOf(patterns);
        return cachedIgnorePatterns;
    }

    public static void resetIgnorePatterns() { cachedIgnorePatterns = null; }
    @Tool(name = "list", description = "List directory contents with name, type, and size")
    public Map<String, Object> list(
            @ToolParam(description = "Directory path to list, defaults to current directory", required = false) String path) {
        log.info("=== Tool call: list === path={}", path);
        try {
            Path dir;
            try {
                dir = DigitalSpaceFsPathHelper.resolveReadRoot(path);
            } catch (DigitalSpacePathGuard.ForbiddenPathException e) {
                return Map.of("error", DigitalSpaceFsPathHelper.readPathError(e));
            }
            if (!Files.isDirectory(dir)) {
                return Map.of("error", "Not a directory: " + (path != null ? path : "."));
            }

            List<Map<String, Object>> files = new ArrayList<>();
            try (Stream<Path> stream = Files.list(dir)) {
                Path materialsRoot = RequestCtx.currentMaterialsRoot();
                for (Path entry : stream.toList()) {
                    if (materialsRoot != null && !DigitalSpacePathGuard.isVisibleUnderMaterialsRoot(materialsRoot, entry)) {
                        continue;
                    }
                    if (shouldIgnore(dir, entry)) continue;
                    Map<String, Object> info = new java.util.HashMap<>();
                    info.put("name", entry.getFileName().toString());
                    info.put("type", Files.isDirectory(entry) ? "directory" : "file");
                    if (Files.isRegularFile(entry)) {
                        info.put("size", Files.size(entry));
                    } else {
                        info.put("size", 0);
                    }
                    files.add(info);
                }
            }
            files.sort(Comparator.comparing(m -> String.valueOf(m.get("name"))));

            String displayOutput = buildDisplayOutput(files);
            return Map.of(
                    "title", dir.toString(),
                    "metadata", Map.of("count", files.size()),
                    "output", displayOutput,
                    "files", files,
                    "count", files.size()
            );
        } catch (IOException e) {
            log.error("list error: {}", e.getMessage());
            return Map.of("error", "Failed to list directory: " + e.getMessage());
        }
    }

    private String buildDisplayOutput(List<Map<String, Object>> files) {
        StringBuilder sb = new StringBuilder();
        sb.append("目录文件列表:\n\n");
        for (Map<String, Object> file : files) {
            String name = String.valueOf(file.get("name"));
            String type = String.valueOf(file.get("type"));
            if ("directory".equals(type) && !name.endsWith("/")) {
                name = name + "/";
            }
            sb.append(name).append("\n");
        }
        return sb.toString().trim();
    }

    private boolean shouldIgnore(Path rootDir, Path entry) {
        String relative = rootDir.relativize(entry).toString().replace('\\', '/');
        for (String pattern : ignorePatterns()) {
            if (matchesIgnorePattern(relative, pattern)) return true;
        }
        return false;
    }

    private boolean matchesIgnorePattern(String relativePath, String pattern) {
        String normalizedPath = relativePath.startsWith("./") ? relativePath.substring(2) : relativePath;
        if (pattern.endsWith("/")) {
            String dirPrefix = pattern.substring(0, pattern.length() - 1);
            return normalizedPath.equals(dirPrefix) || normalizedPath.startsWith(dirPrefix + "/");
        }
        return normalizedPath.equals(pattern) || normalizedPath.startsWith(pattern + "/");
    }

    /**
     * ToolDef.define() — returns ToolDef.Info with JSON Schema for parameters.
     */
    public static ToolInfo define() {
        return ToolDefintion.define(
                "list",
                "List directory contents with name, type, and size",
                """
                {
                  "type": "object",
                  "properties": {
                    "path": { "type": "string", "description": "Directory path to list, defaults to current directory", "default": "." }
                  },
                  "required": []
                }
                """,
                PROMPT_EN,
                PROMPT_ZH);
    }

}
