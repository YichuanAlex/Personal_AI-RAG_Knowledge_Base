package com.winning.ihs.agentrt.base.action;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.model.Result;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.base.agtdto.MemorySearchRequest;
import com.winning.ihs.agentrt.base.agtdto.MemoryWriteRequest;
import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.base.service.MemoryService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 记忆管理路由 — 对齐 TS memory segment。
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

    /** GET /memory/get — 读取指定路径的记忆内容 */
    @GetMapping("/get")
    public Result<Map<String, Object>> getMemory(@RequestParam String directory,
                                                 @RequestParam(required = false) String userId,
                                                 @RequestParam String path) {
        var memory = MemoryService.INSTANCE.get(directory, effectiveUserId(userId), path);
        if (memory == null) return Result.error(404, "Memory not found");
        return Result.success(Map.of("content", memory.getContent(), "path", memory.getPath(), "updatedAt", memory.getUpdatedAt()));
    }

    /** POST /memory/append — 向指定路径追加记忆内容（委托MemoryService，含安全扫描+审计） */
    @PostMapping("/append")
    public Result<Map<String, Object>> appendMemory(@RequestBody MemoryWriteRequest request) {
        String uid = effectiveUserId(request.getUserId());
        Memory memory = MemoryService.INSTANCE.append(request.getDirectory(), uid, request.getPath(), request.getContent());
        if (memory == null) return Result.error(403, "Content blocked by ContentScanner");
        return Result.success(Map.of("path", memory.getPath(), "updatedAt", memory.getUpdatedAt()));
    }

    /** POST /memory/write — 覆盖写入指定路径的记忆内容（委托MemoryService，含安全扫描+审计） */
    @PostMapping("/write")
    public Result<Map<String, Object>> writeMemory(@RequestBody MemoryWriteRequest request) {
        String uid = effectiveUserId(request.getUserId());
        Memory memory = MemoryService.INSTANCE.write(request.getDirectory(), uid, request.getPath(), request.getContent());
        if (memory == null) return Result.error(403, "Content blocked by ContentScanner");
        return Result.success(Map.of("path", memory.getPath(), "updatedAt", memory.getUpdatedAt()));
    }

    /** POST /memory/remove — 删除指定路径的记忆 */
    @PostMapping("/remove")
    public Result<Void> removeMemory(@RequestBody Map<String, String> params) {
        MemoryService.INSTANCE.remove(params.get("directory"), effectiveUserId(params.get("userId")), params.get("path"));
        return Result.success();
    }

    /** POST /memory/search — 搜索记忆内容（hybridSearch + 衰减过滤） */
    @PostMapping("/search")
    public Result<List<Object>> searchMemory(@RequestBody MemorySearchRequest request) {
        String uid = effectiveUserId(request.getUserId());
        List<Memory> results = MemoryService.INSTANCE.hybridSearch(
                request.getQuery(),
                request.getDirectory(),
                uid,
                request.getMaxResults(),
                request.getMinScore());
        return Result.success((List<Object>) (List<?>) results);
    }

    /** GET /memory/list — 列出指定目录下所有记忆路径 */
    @GetMapping("/list")
    public Result<List<String>> listMemoryPaths(@RequestParam String directory,
                                                  @RequestParam(required = false) String userId) {
        return Result.success(MemoryService.INSTANCE.listPaths(directory, effectiveUserId(userId)));
    }

    /** POST /memory/archive — 归档指定会话的记忆数据 */
    @PostMapping("/archive")
    public Result<Map<String, Object>> archiveMemory(@RequestBody Map<String, String> params) {
        String uid = effectiveUserId(params.get("userId"));
        MemoryService.INSTANCE.archiveSession(params.get("sessionId"), uid, params.getOrDefault("directory", "memory"));
        return Result.success(Map.of("archived", true));
    }
}