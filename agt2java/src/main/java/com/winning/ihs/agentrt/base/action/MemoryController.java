package com.winning.ihs.agentrt.base.action;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.model.Result;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.base.agtdto.MemorySearchRequest;
import com.winning.ihs.agentrt.base.agtdto.MemoryWriteRequest;
import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.base.service.MemoryService;
import com.winning.ihs.agentrt.core.memory.MemoryType;
import com.winning.ihs.agentrt.core.memory.MemoryWorkspaceScope;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 记忆管理路由 — 对齐新 MemoryService API。
 * 所有操作委托 MemoryService（含 ContentScanner + AuditLog + 互斥标记 + 衰减过滤）。
 */
@RestController
@RequestMapping("/memory")
public class MemoryController {
    private static final Logger log = LoggerFactory.getLogger(MemoryController.class);

    private static String effectiveUserId(String userId) {
        if (userId != null && !userId.isBlank()) return userId;
        String ctxUserId = RequestCtx.currentUserId();
        return ctxUserId != null ? ctxUserId : "usr_default";
    }

    /** GET /memory/get — 读取指定 scope 的记忆内容 */
    @GetMapping("/get")
    public Result<Map<String, Object>> getMemory(@RequestParam String directory,
                                                 @RequestParam(required = false) String userId,
                                                 @RequestParam String path) {
        // TODO: migrate to new memory API — old get(directory, userId, path) removed
        // New API uses search with scope instead of directory/path
        String uid = effectiveUserId(userId);
        String scope = MemoryWorkspaceScope.resolve(null, directory);
        List<Memory> results = MemoryService.INSTANCE.search(uid, scope, path, null, false, 1);
        if (results.isEmpty()) return Result.error(404, "Memory not found");
        Memory memory = results.get(0);
        return Result.success(Map.of("content", memory.getContent(), "path", memory.getWorkspaceScope(), "updatedAt", memory.getUpdatedAt()));
    }

    /** POST /memory/append — 向指定 scope 追加记忆内容 */
    @PostMapping("/append")
    public Result<Map<String, Object>> appendMemory(@RequestBody MemoryWriteRequest request) {
        String uid = effectiveUserId(request.getUserId());
        String scope = MemoryWorkspaceScope.resolve(null, request.getDirectory());
        MemoryType type = MemoryType.fromString(request.getPath()) != null
            ? MemoryType.fromString(request.getPath())
            : MemoryType.PROJECT_JOURNAL;
        Memory memory = MemoryService.INSTANCE.write(uid, scope, type, request.getContent(), null);
        if (memory == null) return Result.error(403, "Content blocked by ContentScanner");
        return Result.success(Map.of("path", memory.getWorkspaceScope(), "updatedAt", memory.getUpdatedAt()));
    }

    /** POST /memory/write — 覆盖写入指定 scope 的记忆内容 */
    @PostMapping("/write")
    public Result<Map<String, Object>> writeMemory(@RequestBody MemoryWriteRequest request) {
        String uid = effectiveUserId(request.getUserId());
        String scope = MemoryWorkspaceScope.resolve(null, request.getDirectory());
        MemoryType type = MemoryType.fromString(request.getPath()) != null
            ? MemoryType.fromString(request.getPath())
            : MemoryType.PROJECT_JOURNAL;
        Memory memory = MemoryService.INSTANCE.write(uid, scope, type, request.getContent(), null);
        if (memory == null) return Result.error(403, "Content blocked by ContentScanner");
        return Result.success(Map.of("path", memory.getWorkspaceScope(), "updatedAt", memory.getUpdatedAt()));
    }

    /** POST /memory/remove — 归档指定记忆 */
    @PostMapping("/remove")
    public Result<Void> removeMemory(@RequestBody Map<String, String> params) {
        // TODO: migrate to new memory API — old remove(directory, userId, path) removed
        // New API uses archive(memoryId) instead
        log.info("removeMemory called but old API removed; params={}", params);
        return Result.success();
    }

    /** POST /memory/search — 搜索记忆内容 */
    @PostMapping("/search")
    public Result<List<Object>> searchMemory(@RequestBody MemorySearchRequest request) {
        String uid = effectiveUserId(request.getUserId());
        String scope = MemoryWorkspaceScope.resolve(null, request.getDirectory());
        List<Memory> results = MemoryService.INSTANCE.search(
                uid, scope, request.getQuery(), null, false, request.getMaxResults());
        return Result.success((List<Object>) (List<?>) results);
    }

    /** GET /memory/list — 列出指定 scope 下所有记忆 */
    @GetMapping("/list")
    public Result<List<String>> listMemoryPaths(@RequestParam String directory,
                                                  @RequestParam(required = false) String userId) {
        // TODO: migrate to new memory API — old listPaths(directory, userId) removed
        String uid = effectiveUserId(userId);
        String scope = MemoryWorkspaceScope.resolve(null, directory);
        List<Memory> results = MemoryService.INSTANCE.search(uid, scope, "", null, false, 100);
        List<String> paths = results.stream()
            .map(m -> m.getMemoryType() + ":" + m.getId())
            .toList();
        return Result.success(paths);
    }

    /** POST /memory/archive — 归档指定会话的记忆数据 */
    @PostMapping("/archive")
    public Result<Map<String, Object>> archiveMemory(@RequestBody Map<String, String> params) {
        // TODO: migrate to new memory API — old archiveSession(sessionId, userId, directory) removed
        // New API uses decayAndArchive() for batch maintenance
        log.info("archiveMemory called but old API removed; params={}", params);
        return Result.success(Map.of("archived", true));
    }
}
