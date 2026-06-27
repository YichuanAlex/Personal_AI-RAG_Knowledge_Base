package com.winning.ihs.agentrt.tools.mem;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.base.service.MemoryService;
import com.winning.ihs.agentrt.core.memory.MemoryStatus;
import com.winning.ihs.agentrt.core.memory.MemoryStore;
import com.winning.ihs.agentrt.core.memory.MemoryType;
import com.winning.ihs.agentrt.core.memory.MemoryWorkspaceScope;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** 记忆管理 UI 共享逻辑 — 可见范围合并、筛选、摘要推导 */
public final class MemoryManagementSupport {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int COLLECT_LIMIT = 500;
    private static final String[] PORTRAIT_CHAPTERS = {
            "概况与架构", "技术栈与决策", "协作与流程", "进展与里程碑"
    };

    private MemoryManagementSupport() {}

    public static String resolveWorkspaceScope(String directory) {
        if (directory == null || directory.isBlank()) {
            return MemoryWorkspaceScope.GLOBAL;
        }
        return MemoryWorkspaceScope.resolve(null, directory);
    }

    public static List<Memory> collectVisibleMemories(String userId, String directory) {
        MemoryStore store = requireStore();
        String wsScope = resolveWorkspaceScope(directory);

        List<Memory> global = store.findActiveByScope(userId, MemoryWorkspaceScope.GLOBAL, COLLECT_LIMIT).stream()
                .filter(m -> m.getType() != null && m.getType().isUserLevel())
                .toList();

        List<Memory> workspace = store.findActiveByScope(userId, wsScope, COLLECT_LIMIT).stream()
                .filter(m -> m.getType() != null && m.getType().isWorkspaceLevel())
                .filter(m -> wsScope.equals(normalizeScope(m.getWorkspaceScope())))
                .toList();

        LinkedHashMap<String, Memory> merged = new LinkedHashMap<>();
        for (Memory memory : global) {
            merged.put(memory.getId(), memory);
        }
        for (Memory memory : workspace) {
            merged.put(memory.getId(), memory);
        }
        return new ArrayList<>(merged.values());
    }

    public static List<Memory> collectArchivedMemories(String userId, String directory) {
        MemoryStore store = requireStore();
        String wsScope = resolveWorkspaceScope(directory);

        List<Memory> global = store.findArchivedByScope(userId, MemoryWorkspaceScope.GLOBAL, COLLECT_LIMIT).stream()
                .filter(m -> m.getType() != null && m.getType().isUserLevel())
                .toList();

        List<Memory> workspace = store.findArchivedByScope(userId, wsScope, COLLECT_LIMIT).stream()
                .filter(m -> m.getType() != null && m.getType().isWorkspaceLevel())
                .filter(m -> wsScope.equals(normalizeScope(m.getWorkspaceScope())))
                .toList();

        LinkedHashMap<String, Memory> merged = new LinkedHashMap<>();
        for (Memory memory : global) {
            merged.put(memory.getId(), memory);
        }
        for (Memory memory : workspace) {
            merged.put(memory.getId(), memory);
        }
        return new ArrayList<>(merged.values());
    }

    public static MemoryListResult listVisible(String userId, String directory, MemoryListQuery query) {
        MemoryListQuery q = query != null ? query : new MemoryListQuery();
        List<Memory> source = q.getStatus() == MemoryStatus.ARCHIVED
                ? collectArchivedMemories(userId, directory)
                : collectVisibleMemories(userId, directory);
        List<Memory> all = source.stream()
                .filter(m -> matchesStatus(m, q.getStatus()))
                .filter(m -> matchesFilters(m, q, resolveWorkspaceScope(directory)))
                .sorted(Comparator.comparing(Memory::getUpdatedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();

        int page = Math.max(q.getPage(), 1);
        int size = q.getSize() > 0 ? q.getSize() : 50;
        int from = (page - 1) * size;
        if (from >= all.size()) {
            return new MemoryListResult(List.of(), all.size());
        }
        int to = Math.min(from + size, all.size());
        return new MemoryListResult(all.subList(from, to), all.size());
    }

    public static Map<String, Object> buildSummary(String userId, String directory) {
        List<Memory> active = collectVisibleMemories(userId, directory);
        String wsScope = resolveWorkspaceScope(directory);

        int globalCount = 0;
        int workspaceCount = 0;
        int longTermCount = 0;
        Map<String, Integer> byType = new LinkedHashMap<>();

        for (Memory memory : active) {
            MemoryType type = memory.getType();
            if (type == null) continue;
            byType.merge(type.name(), 1, Integer::sum);
            if (type.isLongTerm()) longTermCount++;
            if (normalizeScope(memory.getWorkspaceScope()).isEmpty()) {
                globalCount++;
            } else if (wsScope.equals(normalizeScope(memory.getWorkspaceScope()))) {
                workspaceCount++;
            }
        }

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("directory", directory);
        summary.put("totalMemoryCount", active.size());
        summary.put("globalCount", globalCount);
        summary.put("workspaceCount", workspaceCount);
        summary.put("longTermCount", longTermCount);
        summary.put("archiveCount", collectArchivedMemories(userId, directory).size());
        summary.put("types", byType);
        return summary;
    }

    public static String deriveSummary(Memory memory) {
        if (memory == null || memory.getContent() == null) {
            return "";
        }
        if (memory.getType() == MemoryType.PROJECT_PORTRAIT) {
            int chapters = countPortraitChapters(memory.getContent());
            return chapters > 0 ? "项目画像 · " + chapters + " 章" : "项目画像";
        }
        String content = memory.getContent().trim();
        if (content.length() <= 40) {
            return content;
        }
        return content.substring(0, 40) + "…";
    }

    public static String typeLabel(MemoryType type) {
        if (type == null) return "";
        return switch (type) {
            case IDENTITY -> "身份";
            case PREFERENCE -> "偏好";
            case PRACTICE -> "习惯";
            case PROJECT_PORTRAIT -> "画像";
            case PROJECT_JOURNAL -> "日志";
            case PROJECT_LESSON -> "教训";
        };
    }

    public static String durationLabel(MemoryType type) {
        if (type == null) return "";
        return type.isLongTerm() ? "长期" : "短期";
    }

    public static boolean isGlobalMount(Memory memory) {
        return memory != null && normalizeScope(memory.getWorkspaceScope()).isEmpty();
    }

    public static String originFromMetadata(String metadataJson) {
        Map<String, Object> meta = parseMetadata(metadataJson);
        if ("ui".equals(meta.get("_origin"))) {
            return "ui";
        }
        if (meta.containsKey("sourceSessionId")) {
            return "extract";
        }
        return "unknown";
    }

    public static String sourceHintFromMetadata(String metadataJson) {
        Map<String, Object> meta = parseMetadata(metadataJson);
        Object sessionId = meta.get("sourceSessionId");
        if (sessionId instanceof String s && !s.isBlank()) {
            return s.length() > 8 ? s.substring(0, 8) + "…" : s;
        }
        if ("ui".equals(meta.get("_origin"))) {
            return "手动创建";
        }
        return null;
    }

    private static boolean matchesStatus(Memory memory, MemoryStatus status) {
        if (status == null || status == MemoryStatus.ACTIVE) {
            return memory.isActive();
        }
        return memory.getStatusEnum() == status;
    }

    private static boolean matchesFilters(Memory memory, MemoryListQuery query, String wsScope) {
        MemoryType type = memory.getType();
        if (query.getType() != null && type != query.getType()) {
            return false;
        }
        if (query.getDuration() == MemoryListQuery.DurationFilter.LONG && (type == null || !type.isLongTerm())) {
            return false;
        }
        if (query.getDuration() == MemoryListQuery.DurationFilter.SHORT && (type == null || !type.isShortTerm())) {
            return false;
        }
        if (query.getMount() == MemoryListQuery.MountFilter.GLOBAL && !isGlobalMount(memory)) {
            return false;
        }
        if (query.getMount() == MemoryListQuery.MountFilter.WORKSPACE
                && !wsScope.equals(normalizeScope(memory.getWorkspaceScope()))) {
            return false;
        }
        String keyword = query.getKeyword();
        if (keyword != null && !keyword.isBlank()) {
            String lower = keyword.trim().toLowerCase(Locale.ROOT);
            String content = memory.getContent() != null ? memory.getContent().toLowerCase(Locale.ROOT) : "";
            if (!content.contains(lower)) {
                return false;
            }
        }
        return true;
    }

    private static int countPortraitChapters(String content) {
        if (content == null || content.isBlank()) {
            return 0;
        }
        int count = 0;
        for (String chapter : PORTRAIT_CHAPTERS) {
            int idx = content.indexOf(chapter);
            if (idx < 0) continue;
            String after = content.substring(idx + chapter.length()).trim();
            if (after.startsWith(":") || after.startsWith("：")) {
                after = after.substring(1).trim();
            }
            if (!after.isBlank() && after.length() >= 20) {
                count++;
            }
        }
        return count;
    }

    private static Map<String, Object> parseMetadata(String metadataJson) {
        if (metadataJson == null || metadataJson.isBlank()) {
            return Map.of();
        }
        try {
            return JSON.readValue(metadataJson, new TypeReference<>() {});
        } catch (Exception e) {
            return Map.of();
        }
    }

    private static String normalizeScope(String scope) {
        return scope != null ? scope : MemoryWorkspaceScope.GLOBAL;
    }

    private static MemoryStore requireStore() {
        if (MemoryService.INSTANCE == null || MemoryService.INSTANCE.getStore() == null) {
            throw new IllegalStateException("MemoryService not initialized");
        }
        return MemoryService.INSTANCE.getStore();
    }
}
