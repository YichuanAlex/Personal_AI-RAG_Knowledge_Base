package com.winning.ihs.agentic.modules.memory;

import com.winning.ihs.agentic.common.exception.AppException;
import com.winning.ihs.agentic.common.response.PageResponse;
import com.winning.ihs.agentic.modules.memory.dto.*;
import com.winning.ihs.agentrt.base.api.MemoryApi;
import com.winning.ihs.agentrt.base.api.MemoryApiHolder;
import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.core.memory.MemoryStatus;
import com.winning.ihs.agentrt.core.memory.MemoryType;
import com.winning.ihs.agentrt.tools.mem.MemoryListQuery;
import com.winning.ihs.agentrt.tools.mem.MemoryListResult;
import com.winning.ihs.agentrt.tools.mem.MemoryManagementSupport;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class MemoryManagementService {

    private static final String DEFAULT_USER = "usr_default";
    private static final int MAX_CONTENT = 300;
    private static final int MAX_PORTRAIT_CONTENT = 3000;

    public MemorySummaryView summary(String directory, String userId) {
        requireDirectory(directory);
        Map<String, Object> raw = requireMemoryApi().summary(resolveUserId(userId), directory);
        MemorySummaryView view = new MemorySummaryView();
        view.setDirectory(directory);
        view.setTotalMemoryCount(intVal(raw.get("totalMemoryCount")));
        view.setGlobalCount(intVal(raw.get("globalCount")));
        view.setWorkspaceCount(intVal(raw.get("workspaceCount")));
        view.setLongTermCount(intVal(raw.get("longTermCount")));
        view.setArchiveCount(intVal(raw.get("archiveCount")));
        Object types = raw.get("types");
        if (types instanceof Map<?, ?> map) {
            Map<String, Integer> typed = new LinkedHashMap<>();
            map.forEach((k, v) -> typed.put(String.valueOf(k), intVal(v)));
            view.setTypes(typed);
        }
        return view;
    }

    public PageResponse<MemoryView> list(MemoryListRequest req) {
        requireDirectory(req.getDirectory());
        MemoryListQuery query = toQuery(req);
        MemoryListResult result = requireMemoryApi().listVisible(resolveUserId(req.getUserId()), req.getDirectory(), query);
        List<MemoryView> views = result.getItems().stream()
                .map(m -> toView(m, req.getDirectory()))
                .toList();
        int page = query.getPage();
        int size = query.getSize();
        return PageResponse.of(views, result.getTotal(), page, size);
    }

    public MemoryView detail(String id, String directory) {
        requireDirectory(directory);
        Memory memory = requireMemoryApi().getById(id);
        if (memory == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Memory not found: " + id);
        }
        return toView(memory, directory);
    }

    public MemoryView create(MemoryCreateRequest req) {
        requireDirectory(req.getDirectory());
        if (req.getContent() == null || req.getContent().isBlank()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "content is required");
        }
        MemoryType type = parseTabOrType(req.getMemoryType());
        if (type == null) {
            throw new AppException(HttpStatus.BAD_REQUEST, "memoryType is required");
        }
        validateContentLength(type, req.getContent());
        if (type == MemoryType.PROJECT_PORTRAIT) {
            if (req.getPortraitChapter() == null || req.getPortraitChapter().isBlank()) {
                throw new AppException(HttpStatus.BAD_REQUEST, "portraitChapter is required for PROJECT_PORTRAIT");
            }
            if (req.getContent().trim().length() < 20) {
                throw new AppException(HttpStatus.BAD_REQUEST, "portrait content must be at least 20 characters");
            }
        }

        String wsScope = MemoryManagementSupport.resolveWorkspaceScope(req.getDirectory());
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("_origin", "ui");
        if (type == MemoryType.PROJECT_PORTRAIT) {
            metadata.put("chapter", req.getPortraitChapter().trim());
        }

        String userId = req.getUserId() != null && !req.getUserId().isBlank()
                ? req.getUserId().trim() : resolveUserId(null);
        Memory created = requireMemoryApi().create(userId, wsScope, type, req.getContent().trim(), metadata);
        if (created == null) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Failed to create memory (content blocked or invalid)");
        }
        return toView(created, req.getDirectory());
    }

    public MemoryView update(MemoryUpdateRequest req) {
        if (req.getId() == null || req.getId().isBlank()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "id is required");
        }
        Memory existing = requireMemoryApi().getById(req.getId());
        if (existing == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Memory not found: " + req.getId());
        }
        if (req.getContent() != null && !req.getContent().isBlank()) {
            validateContentLength(existing.getType(), req.getContent());
        }
        Map<String, Object> metadata = null;
        if (existing.getType() == MemoryType.PROJECT_PORTRAIT && req.getPortraitChapter() != null) {
            metadata = new LinkedHashMap<>();
            metadata.put("chapter", req.getPortraitChapter().trim());
            metadata.put("_origin", "ui");
        }
        Memory updated = requireMemoryApi().update(
                req.getId(),
                req.getContent() != null ? req.getContent().trim() : null,
                null,
                metadata);
        return toView(updated, null);
    }

    public void archive(String id) {
        if (!requireMemoryApi().archiveById(id)) {
            throw new AppException(HttpStatus.NOT_FOUND, "Memory not found or already archived: " + id);
        }
    }

    public void restore(String id) {
        if (!requireMemoryApi().restoreById(id)) {
            throw new AppException(HttpStatus.NOT_FOUND, "Memory not found or not archived: " + id);
        }
    }

    public void delete(String id) {
        if (!requireMemoryApi().deleteById(id)) {
            throw new AppException(HttpStatus.NOT_FOUND, "Memory not found: " + id);
        }
    }

    private MemoryListQuery toQuery(MemoryListRequest req) {
        MemoryListQuery query = new MemoryListQuery();
        query.setKeyword(req.getKeyword());
        query.setType(parseTabOrType(req.getTab()));
        query.setDuration(parseDuration(req.getDuration()));
        query.setMount(parseMount(req.getMount()));
        query.setStatus(parseStatus(req.getStatus()));
        query.setPage(req.getPage() != null ? req.getPage() : 1);
        query.setSize(req.getSize() != null ? req.getSize() : 50);
        return query;
    }

    private static MemoryListQuery.DurationFilter parseDuration(String duration) {
        if (duration == null || duration.isBlank() || "all".equalsIgnoreCase(duration)) {
            return MemoryListQuery.DurationFilter.ALL;
        }
        return switch (duration.toLowerCase()) {
            case "long" -> MemoryListQuery.DurationFilter.LONG;
            case "short" -> MemoryListQuery.DurationFilter.SHORT;
            default -> MemoryListQuery.DurationFilter.ALL;
        };
    }

    private static MemoryListQuery.MountFilter parseMount(String mount) {
        if (mount == null || mount.isBlank() || "all".equalsIgnoreCase(mount)) {
            return MemoryListQuery.MountFilter.ALL;
        }
        return switch (mount.toLowerCase()) {
            case "global" -> MemoryListQuery.MountFilter.GLOBAL;
            case "workspace" -> MemoryListQuery.MountFilter.WORKSPACE;
            default -> MemoryListQuery.MountFilter.ALL;
        };
    }

    private static MemoryStatus parseStatus(String status) {
        if (status == null || status.isBlank() || "active".equalsIgnoreCase(status)) {
            return MemoryStatus.ACTIVE;
        }
        if ("archived".equalsIgnoreCase(status)) {
            return MemoryStatus.ARCHIVED;
        }
        return MemoryStatus.ACTIVE;
    }

    /** 页签 id 或 enum 名 → MemoryType */
    static MemoryType parseTabOrType(String value) {
        if (value == null || value.isBlank() || "all".equalsIgnoreCase(value)) {
            return null;
        }
        return switch (value.toLowerCase()) {
            case "identity" -> MemoryType.IDENTITY;
            case "preference" -> MemoryType.PREFERENCE;
            case "practice", "habit" -> MemoryType.PRACTICE;
            case "portrait" -> MemoryType.PROJECT_PORTRAIT;
            case "journal" -> MemoryType.PROJECT_JOURNAL;
            case "lesson" -> MemoryType.PROJECT_LESSON;
            default -> MemoryType.fromString(value.toUpperCase());
        };
    }

    private MemoryView toView(Memory memory, String directory) {
        MemoryView view = new MemoryView();
        MemoryType type = memory.getType();
        view.setId(memory.getId());
        view.setMemoryType(type != null ? type.name() : memory.getMemoryType());
        view.setTypeLabel(MemoryManagementSupport.typeLabel(type));
        view.setDuration(type != null && type.isLongTerm() ? "long" : "short");
        view.setDurationLabel(MemoryManagementSupport.durationLabel(type));
        boolean global = MemoryManagementSupport.isGlobalMount(memory);
        view.setMount(global ? "global" : "workspace");
        view.setMountLabel(global ? "全局" : resolveMountLabel(memory.getWorkspaceScope(), directory));
        view.setWorkspaceScope(memory.getWorkspaceScope() != null ? memory.getWorkspaceScope() : "");
        view.setContent(memory.getContent());
        view.setSummary(MemoryManagementSupport.deriveSummary(memory));
        view.setStatus(memory.getStatus() != null ? memory.getStatus() : MemoryStatus.ACTIVE.name());
        view.setConfidence(memory.getConfidence() != null ? memory.getConfidence() : 1.0);
        view.setOrigin(MemoryManagementSupport.originFromMetadata(memory.getMetadata()));
        view.setSourceHint(MemoryManagementSupport.sourceHintFromMetadata(memory.getMetadata()));
        view.setCreatedAt(toEpochMs(memory.getCreatedAt()));
        view.setUpdatedAt(toEpochMs(memory.getUpdatedAt()));
        Map<String, Object> meta = parseMetadata(memory.getMetadata());
        Object chapter = meta.get("chapter");
        if (chapter instanceof String s && !s.isBlank()) {
            view.setPortraitChapter(s);
        }
        return view;
    }

    private static String resolveMountLabel(String workspaceScope, String directory) {
        if (directory != null && !directory.isBlank()) {
            if (directory.contains("/")) {
                return directory.substring(directory.lastIndexOf('/') + 1);
            }
            return directory;
        }
        if (workspaceScope == null || workspaceScope.isBlank()) {
            return "全局";
        }
        int idx = workspaceScope.indexOf(':');
        return idx >= 0 ? workspaceScope.substring(idx + 1) : workspaceScope;
    }

    private static void validateContentLength(MemoryType type, String content) {
        int max = type == MemoryType.PROJECT_PORTRAIT ? MAX_PORTRAIT_CONTENT : MAX_CONTENT;
        if (content.length() > max) {
            throw new AppException(HttpStatus.BAD_REQUEST, "content exceeds max length " + max);
        }
    }

    private static Map<String, Object> parseMetadata(String json) {
        if (json == null || json.isBlank()) return Map.of();
        try {
            return new com.fasterxml.jackson.databind.ObjectMapper()
                    .readValue(json, new com.fasterxml.jackson.core.type.TypeReference<>() {});
        } catch (Exception e) {
            return Map.of();
        }
    }

    private static long toEpochMs(Instant instant) {
        return instant != null ? instant.toEpochMilli() : 0L;
    }

    private static int intVal(Object value) {
        if (value instanceof Number n) return n.intValue();
        return 0;
    }

    private static void requireDirectory(String directory) {
        if (directory == null || directory.isBlank()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "directory is required");
        }
    }

    private static String resolveUserId(String userId) {
        if (userId != null && !userId.isBlank()) {
            return userId.trim();
        }
        return DEFAULT_USER;
    }

    private static MemoryApi requireMemoryApi() {
        MemoryApi api = MemoryApiHolder.INSTANCE;
        if (api == null) {
            throw new AppException(HttpStatus.SERVICE_UNAVAILABLE, "Memory is not enabled");
        }
        return api;
    }
}
