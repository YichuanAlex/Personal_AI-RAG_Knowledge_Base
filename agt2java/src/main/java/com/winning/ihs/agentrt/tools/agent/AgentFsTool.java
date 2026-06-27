package com.winning.ihs.agentrt.tools.agent;

import com.winning.ihs.agentrt.asset.bundle.BundleAssetType;
import com.winning.ihs.agentrt.asset.space.SystemWriteScope;
import com.winning.ihs.agentrt.tools.base.OtherTool;
import com.winning.ihs.agentrt.tools.base.ToolDefintion;
import com.winning.ihs.agentrt.tools.base.ToolInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * agent_fs 工具 — 在当前调用方（普通 dgspace 智能体/分身）自己的 .agent bundle 资源子目录内读写。
 *
 * <p>作用域由 {@link SystemWriteScope} 解析：普通智能体限定到 {@code dgspace/agents/{id}/.agent}，
 * 分身限定到 {@code dgspace/doppel/{userCode}/{avatarId}/.agent}。
 * 仅允许在 {@link BundleAssetType} 资源子目录（skills/tools/mcp/knowledge/a2ui/rest/dbs/jobs）内操作，
 * 不能越界到别的智能体/分身、不能改 .agent/agent.md 等顶层配置（那是 agent_create 的事）。
 *
 * <p>内置 fullAccess 智能体（build/plan/ask）无 .agent bundle，调用返回错误。
 * 所有操作走 {@link SystemWriteScope#resolve} 校验，绕过 DgSpacePathGuard 的 .agent 禁入段。
 */
public class AgentFsTool extends OtherTool {

    private static final Logger log = LoggerFactory.getLogger(AgentFsTool.class);
    public static volatile AgentFsTool INSTANCE;
    public static final String TOOL_ID = "agent_fs";

    public AgentFsTool() {
        INSTANCE = this;
    }

    @Override
    public ToolInfo info() {
        return define();
    }

    public static ToolInfo define() {
        String desc = "Read/write/edit/list/mkdir/remove files inside the current agent's own .agent bundle "
                + "(dgspace/agents/{id}/.agent or dgspace/doppel/{user}/{avatar}/.agent). "
                + "Use this to create or update your own bundle resources: skills, tools, mcp, knowledge, a2ui, rest, dbs, jobs. "
                + "Paths are relative to your .agent root and must stay under one of the resource subdirs "
                + "(skills/ tools/ mcp/ knowledge/ a2ui/ rest/ dbs/ jobs/). "
                + "You CANNOT touch other agents' bundles, system/, or your own .agent/agent.md. "
                + "Built-in full-access agents (build/plan/ask) have no .agent bundle and cannot use this tool. "
                + "After a batch of writes/edits, call operation=reload once to hot-reload so new resources take effect.";
        return ToolDefintion.define(TOOL_ID, desc, """
                {
                  "type": "object",
                  "properties": {
                    "operation": {"type": "string", "enum": ["read", "write", "edit", "list", "mkdir", "remove", "reload"],
                      "description": "File operation to perform. reload = hot-reload after a batch of writes."},
                    "path": {"type": "string", "description": "Path relative to your .agent root. Must be under a resource subdir (e.g. skills/my/SKILL.md)."},
                    "content": {"type": "string", "description": "File content for operation=write."},
                    "oldString": {"type": "string", "description": "Exact text to replace for operation=edit."},
                    "newString": {"type": "string", "description": "Replacement text for operation=edit."},
                    "createDirs": {"type": "boolean", "description": "For write: create parent dirs. Default true."}
                  },
                  "required": ["operation", "path"]
                }
                """);
    }

    @Tool(name = "agent_fs",
            description = "Read/write/edit/list/mkdir/remove files inside your own .agent bundle resource subdirs.")
    public Map<String, Object> execute(
            @ToolParam(description = "Operation: read | write | edit | list | mkdir | remove | reload") String operation,
            @ToolParam(description = "Path relative to your .agent root (e.g. skills/my/SKILL.md)") String path,
            @ToolParam(description = "File content for write", required = false) String content,
            @ToolParam(description = "Exact text to replace for edit", required = false) String oldString,
            @ToolParam(description = "Replacement text for edit", required = false) String newString,
            @ToolParam(description = "For write: create parent dirs. Default true", required = false) Boolean createDirs) {

        log.info("=== Tool call: agent_fs === op={} path={} caller={}", operation, path, currentCallerName());

        SystemWriteScope scope = SystemWriteScope.current();
        if (scope == null) {
            return Map.of("success", false,
                    "error", "当前调用方无 .agent bundle 写作用域（内置管理智能体或未绑定数字空间智能体/分身）");
        }

        try {
            return switch (normalize(operation)) {
                case "read" -> doRead(scope, path);
                case "write" -> doWrite(scope, path, content, createDirs);
                case "edit" -> doEdit(scope, path, oldString, newString);
                case "list" -> doList(scope, path);
                case "mkdir" -> doMkdir(scope, path);
                case "remove" -> doRemove(scope, path);
                case "reload" -> doReload(scope);
                default -> Map.of("success", false, "error", "未知 operation: " + operation);
            };
        } catch (IllegalArgumentException e) {
            return Map.of("success", false, "error", e.getMessage());
        } catch (Exception e) {
            log.warn("agent_fs failed: op={} path={} err={}", operation, path, e.getMessage());
            return Map.of("success", false, "error", "操作失败: " + e.getMessage());
        }
    }

    // ── 操作实现 ──

    private Map<String, Object> doReload(SystemWriteScope scope) {
        try {
            if (com.winning.ihs.agentrt.asset.space.DgspaceService.INSTANCE != null) {
                com.winning.ihs.agentrt.asset.space.DgspaceService.INSTANCE.reload();
            }
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("success", true);
            out.put("owner", scope.ownerLabel());
            out.put("reloaded", true);
            return out;
        } catch (Exception e) {
            log.warn("agent_fs reload failed: {}", e.getMessage());
            return Map.of("success", false, "error", "热加载失败: " + e.getMessage());
        }
    }

    private Map<String, Object> doRead(SystemWriteScope scope, String path) throws IOException {
        Path resolved = scope.resolve(path);
        if (!Files.isRegularFile(resolved)) {
            return Map.of("success", false, "error", "文件不存在: " + path);
        }
        String text = Files.readString(resolved, StandardCharsets.UTF_8);
        Map<String, Object> out = baseOk(scope, path, resolved);
        out.put("content", text);
        out.put("size", text.length());
        return out;
    }

    private Map<String, Object> doWrite(SystemWriteScope scope, String path, String content, Boolean createDirs)
            throws IOException {
        if (content == null) {
            content = "";
        }
        Path resolved = scope.resolve(path);
        boolean mkdirs = createDirs == null || createDirs;
        if (mkdirs && resolved.getParent() != null) {
            Files.createDirectories(resolved.getParent());
        }
        Files.writeString(resolved, content, StandardCharsets.UTF_8);
        Map<String, Object> out = baseOk(scope, path, resolved);
        out.put("bytes", content.getBytes(StandardCharsets.UTF_8).length);
        return out;
    }

    private Map<String, Object> doEdit(SystemWriteScope scope, String path, String oldString, String newString)
            throws IOException {
        if (oldString == null || oldString.isEmpty()) {
            return Map.of("success", false, "error", "edit 需要 oldString");
        }
        if (newString == null) {
            newString = "";
        }
        if (oldString.equals(newString)) {
            return Map.of("success", false, "error", "oldString 与 newString 相同");
        }
        Path resolved = scope.resolve(path);
        if (!Files.isRegularFile(resolved)) {
            return Map.of("success", false, "error", "文件不存在: " + path);
        }
        String text = Files.readString(resolved, StandardCharsets.UTF_8);
        int idx = text.indexOf(oldString);
        if (idx < 0) {
            return Map.of("success", false, "error", "oldString 未在文件中找到");
        }
        int occurrences = countOccurrences(text, oldString);
        if (occurrences > 1) {
            return Map.of("success", false,
                    "error", "oldString 在文件中出现 " + occurrences + " 次，需唯一；请提供更多上下文");
        }
        String updated = text.substring(0, idx) + newString + text.substring(idx + oldString.length());
        Files.writeString(resolved, updated, StandardCharsets.UTF_8);
        Map<String, Object> out = baseOk(scope, path, resolved);
        out.put("replaced", 1);
        return out;
    }

    private Map<String, Object> doList(SystemWriteScope scope, String path) throws IOException {
        // list 允许列资源子目录本身（如 skills/），path 可以为子目录或更深
        Path resolved = scope.resolve(path);
        if (!Files.isDirectory(resolved)) {
            return Map.of("success", false, "error", "目录不存在: " + path);
        }
        List<Map<String, Object>> entries = new ArrayList<>();
        try (Stream<Path> stream = Files.list(resolved)) {
            for (Path p : stream.sorted(Comparator.comparing(p -> p.getFileName().toString())).toList()) {
                Map<String, Object> e = new LinkedHashMap<>();
                e.put("name", p.getFileName().toString());
                e.put("type", Files.isDirectory(p) ? "dir" : "file");
                if (Files.isRegularFile(p)) {
                    e.put("size", Files.size(p));
                }
                entries.add(e);
            }
        }
        Map<String, Object> out = baseOk(scope, path, resolved);
        out.put("entries", entries);
        out.put("count", entries.size());
        return out;
    }

    private Map<String, Object> doMkdir(SystemWriteScope scope, String path) throws IOException {
        Path resolved = scope.resolve(path);
        Files.createDirectories(resolved);
        Map<String, Object> out = baseOk(scope, path, resolved);
        out.put("created", true);
        return out;
    }

    private Map<String, Object> doRemove(SystemWriteScope scope, String path) throws IOException {
        Path resolved = scope.resolve(path);
        if (!Files.exists(resolved)) {
            return Map.of("success", false, "error", "路径不存在: " + path);
        }
        // 仅允许删空目录或单文件；删非空目录需递归但风险大，这里限制为文件/空目录
        if (Files.isDirectory(resolved)) {
            try (Stream<Path> s = Files.list(resolved)) {
                if (s.findAny().isPresent()) {
                    return Map.of("success", false, "error", "目录非空，拒绝删除（请先清空）");
                }
            }
            Files.delete(resolved);
        } else {
            Files.delete(resolved);
        }
        Map<String, Object> out = baseOk(scope, path, resolved);
        out.put("removed", true);
        return out;
    }

    // ── 辅助 ──

    private static Map<String, Object> baseOk(SystemWriteScope scope, String relPath, Path resolved) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("success", true);
        out.put("owner", scope.ownerLabel());
        out.put("path", relPath);
        out.put("absPath", resolved.toString());
        return out;
    }

    private static String normalize(String op) {
        return op == null ? "" : op.trim().toLowerCase();
    }

    private static int countOccurrences(String text, String sub) {
        int count = 0;
        int idx = 0;
        while ((idx = text.indexOf(sub, idx)) >= 0) {
            count++;
            idx += sub.length();
        }
        return count;
    }

    private static String currentCallerName() {
        try {
            return com.winning.ihs.agentrt.tools.base.ContextHolder.getAgentName();
        } catch (Exception ignored) {
            return null;
        }
    }
}
