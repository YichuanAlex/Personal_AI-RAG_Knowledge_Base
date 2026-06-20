package com.winning.ihs.agentrt.tools.file;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import com.winning.ihs.agentrt.tools.base.ToolDefintion;
import com.winning.ihs.agentrt.tools.base.ToolInfo;
import org.springframework.ai.tool.annotation.Tool;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.gurad.DgSpacePathGuard;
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
public class ListTool extends FsTool {

    private static final String PROMPT_EN =
            "Lists files and directories in a given path. Omit `path` to list the current workspace directory. " +
            "`path` may be absolute or relative under allowed read roots. Common build/vendor dirs are filtered automatically. " +
            "Prefer Glob or Grep when you know which patterns to search.";

    private static final String PROMPT_ZH =
            "列出给定路径下的文件和目录。省略 `path` 则列出当前工作目录。 " +
            "`path` 可以是绝对路径，或在允许读取根下的相对路径。常见构建/依赖目录会自动过滤。 " +
            "若已知搜索模式，通常应优先使用 Glob 或 Grep。";

    @Deprecated
    public static String prompt() {
        return legacyPrompt(PROMPT_EN, PROMPT_ZH);
    }


    @Override
    public ToolInfo info() {
        return define();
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
                dir = DgSpaceFsPathHelper.resolveReadRoot(path);
            } catch (DgSpacePathGuard.ForbiddenPathException e) {
                return Map.of("error", DgSpaceFsPathHelper.readPathError(e));
            }
            if (!Files.isDirectory(dir)) {
                return Map.of("error", "Not a directory: " + (path != null ? path : "."));
            }

            List<Map<String, Object>> files = new ArrayList<>();
            try (Stream<Path> stream = Files.list(dir)) {
                Path materialsRoot = RequestCtx.currentMaterialsRoot();
                for (Path entry : stream.toList()) {
                    if (!DgSpacePathGuard.isVisibleListingEntry(dir, entry, materialsRoot)) {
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
