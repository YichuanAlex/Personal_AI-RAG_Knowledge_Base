package com.winning.ihs.agentrt.tools.mem;

import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.base.service.MemoryService;
import com.winning.ihs.agentrt.core.memory.MemoryType;
import com.winning.ihs.agentrt.core.memory.MemoryWorkspaceScope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** memory_* 工具共享执行逻辑 */
final class MemoryToolExecutor {

    private static final Logger log = LoggerFactory.getLogger(MemoryToolExecutor.class);

    private MemoryToolExecutor() {
    }

    static Map<String, Object> write(String type, String content, String chapter) {
        if (!MemoryToolSupport.isEnabled()) {
            return Map.of("code", 503, "message", "Memory disabled");
        }
        log.info("=== Tool call: memory_write === type={}, chapter={}", type, chapter);
        try {
            MemoryType memType = MemoryType.fromString(type);
            if (memType == null) {
                return Map.of("code", 400, "message", "Invalid type: " + type);
            }
            if (memType == MemoryType.PROJECT_PORTRAIT && (chapter == null || chapter.isBlank())) {
                return Map.of("code", 400, "message", "chapter is required for PROJECT_PORTRAIT");
            }
            String userId = currentUserId();
            String scope = currentScope();
            Memory result = svc().write(userId, scope, memType, content, chapter);
            if (result == null) {
                return Map.of("code", 409, "message", "Write blocked");
            }
            return Map.of("code", 200, "success", true, "memoryId", result.getId());
        } catch (Exception e) {
            log.error("memory_write error: {}", e.getMessage());
            return Map.of("code", 500, "message", "Failed: " + e.getMessage());
        }
    }

    static Map<String, Object> search(
            String query,
            List<String> types,
            Boolean includeArchived,
            Integer limit) {
        if (!MemoryToolSupport.isEnabled()) {
            return Map.of("code", 503, "message", "Memory disabled");
        }
        log.info("=== Tool call: memory_search === query={}", query);
        try {
            List<MemoryType> typeList = null;
            if (types != null && !types.isEmpty()) {
                typeList = types.stream().map(MemoryType::fromString).filter(Objects::nonNull).toList();
            }
            String userId = currentUserId();
            String scope = currentScope();
            List<Memory> results = svc().search(
                    userId, scope, query, typeList,
                    includeArchived != null && includeArchived,
                    limit != null ? limit : 10);
            List<Map<String, Object>> items = results.stream().map(m -> {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", m.getId());
                item.put("type", m.getMemoryType());
                item.put("content", m.getContent());
                item.put("confidence", m.getConfidence());
                item.put("created_at", m.getCreatedAt());
                return item;
            }).toList();
            return Map.of("code", 200, "results", items, "total", items.size());
        } catch (Exception e) {
            log.error("memory_search error: {}", e.getMessage());
            return Map.of("code", 500, "message", "Failed: " + e.getMessage());
        }
    }

    static Map<String, Object> sessionSearch(String query, String sessionId, Integer limit) {
        if (!MemoryToolSupport.isEnabled()) {
            return Map.of("code", 503, "message", "Memory disabled");
        }
        log.info("=== Tool call: session_search === query={}", query);
        try {
            String userId = currentUserId();
            List<Map<String, Object>> results = svc().searchSession(
                    userId, query, sessionId, limit != null ? limit : 10);
            return Map.of("code", 200, "results", results, "total", results.size());
        } catch (Exception e) {
            log.error("session_search error: {}", e.getMessage());
            return Map.of("code", 500, "message", "Failed: " + e.getMessage());
        }
    }

    private static MemoryService svc() {
        return MemoryService.INSTANCE;
    }

    private static String currentUserId() {
        return com.winning.ihs.agentrt.base.server.RequestCtx.currentUserId();
    }

    private static String currentScope() {
        String scope = com.winning.ihs.agentrt.base.server.RequestCtx.currentWorkspaceScope();
        if (scope != null && !scope.isBlank()) {
            return scope;
        }
        String directory = com.winning.ihs.agentrt.base.server.RequestCtx.sessionDirectory();
        if (directory != null && !directory.isBlank()) {
            return MemoryWorkspaceScope.resolve(null, directory);
        }
        return "";
    }
}
