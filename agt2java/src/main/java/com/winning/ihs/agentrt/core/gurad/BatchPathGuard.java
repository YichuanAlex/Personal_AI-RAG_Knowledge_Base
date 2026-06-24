package com.winning.ihs.agentrt.core.gurad;

import com.winning.ihs.agentrt.core.patch.PatchFacade;
import com.winning.ihs.agentrt.tools.batch.BatchInputParser;
import com.winning.ihs.agentrt.core.patch.PatchHunks.ParseResult;
import com.winning.ihs.agentrt.core.patch.PatchHunks.PatchHunk;
import com.winning.ihs.agentrt.core.patch.PatchHunks.UpdateHunk;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * batch 内写文件工具的路径冲突检测：同一文件路径只能出现在一个写类工具调用中。
 */
public final class BatchPathGuard implements AgentGuard {

    static final Set<String> MUTATING_TOOLS = Set.of("write", "edit", "multiedit", "apply_patch");

    public static final BatchPathGuard INSTANCE = new BatchPathGuard();

    private BatchPathGuard() {}

    @Override
    public String guardId() {
        return "batch-path";
    }

    public static String validateUniqueMutationPaths(List<BatchInputParser.BatchCall> calls) {
        Map<String, Set<Integer>> pathToCallIndexes = new HashMap<>();
        for (int i = 0; i < calls.size(); i++) {
            BatchInputParser.BatchCall call = calls.get(i);
            String tool = canonicalToolName(call.tool);
            if (!MUTATING_TOOLS.contains(tool)) continue;
            for (String path : extractMutationPaths(tool, call.parameters)) {
                pathToCallIndexes.computeIfAbsent(path, k -> new HashSet<>()).add(i);
            }
        }
        List<String> conflicts = new ArrayList<>();
        for (Map.Entry<String, Set<Integer>> entry : pathToCallIndexes.entrySet()) {
            if (entry.getValue().size() > 1) conflicts.add(entry.getKey());
        }
        if (conflicts.isEmpty()) return null;
        return "Concurrent mutation on the same file path is not allowed in batch (use one multiedit per file): "
                + String.join(", ", conflicts);
    }

    private static List<String> extractMutationPaths(String tool, Map<String, Object> parameters) {
        List<String> paths = new ArrayList<>();
        if (parameters == null || parameters.isEmpty()) return paths;
        switch (tool) {
            case "write", "edit" -> addPath(paths, firstNonNull(parameters, "path", "filePath", "file_path"));
            case "multiedit" -> extractMultieditPaths(parameters, paths);
            case "apply_patch" -> extractApplyPatchPaths(parameters, paths);
            default -> { }
        }
        return paths.stream().map(BatchPathGuard::normalizePath).filter(p -> !p.isEmpty()).distinct().toList();
    }

    private static void extractMultieditPaths(Map<String, Object> parameters, List<String> paths) {
        Object edits = parameters.get("edits");
        if (!(edits instanceof List<?> list)) return;
        for (Object item : list) {
            if (item instanceof Map<?, ?> map) {
                addPath(paths, firstNonNull(map, "filePath", "path", "file_path"));
            }
        }
    }

    private static void extractApplyPatchPaths(Map<String, Object> parameters, List<String> paths) {
        Object patchText = firstNonNull(parameters, "patchText", "patch_text");
        if (!(patchText instanceof String text) || text.isBlank()) return;
        try {
            ParseResult parsed = PatchFacade.parsePatch(text);
            for (PatchHunk hunk : parsed.getHunks()) {
                addPath(paths, hunk.getPath());
                if (hunk instanceof UpdateHunk update && update.getMovePath() != null) {
                    addPath(paths, update.getMovePath());
                }
            }
        } catch (Exception ignored) {
            // 无法解析时跳过路径检测，由 apply_patch 自身报错
        }
    }

    private static Object firstNonNull(Map<?, ?> map, String... keys) {
        for (String key : keys) {
            if (map.containsKey(key) && map.get(key) != null) return map.get(key);
        }
        return null;
    }

    private static void addPath(List<String> paths, Object raw) {
        if (raw instanceof String s && !s.isBlank()) paths.add(s);
    }

    private static String normalizePath(String raw) {
        try {
            Path normalized = Paths.get(raw.trim()).normalize();
            return normalized.toString();
        } catch (Exception e) {
            return raw.trim();
        }
    }

    public static String canonicalToolName(String toolName) {
        if (toolName == null || toolName.isBlank()) return "";
        String normalized = toolName.trim().toLowerCase();
        if ("patch".equals(normalized)) return "apply_patch";
        return normalized;
    }
}
