package com.winning.ihs.agentrt.base.action;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.model.Result;
import com.winning.ihs.agentrt.base.agtdto.MemorySearchRequest;
import com.winning.ihs.agentrt.base.agtdto.MemoryWriteRequest;
import com.winning.ihs.agentrt.base.service.MemoryService;
import com.winning.ihs.agentrt.core.memory.MemoryFactory;
import com.winning.ihs.agentrt.core.memory.MemoryStore;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 记忆管理路由 — 对齐 TS memory segment。
 *
 * 提供记忆的读取、追加写入、覆盖写入、删除、搜索、路径列表及归档等端点。
 */
@RestController
@RequestMapping("/memory")
public class MemoryController {
    /** 服务端统一日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(MemoryController.class);

    private static MemoryStore store() {
        return MemoryFactory.get();
    }

    private static String effectiveUserId(String userId) {
        return userId != null ? userId : "usr_default";
    }


    /**
     * GET /memory/get — 读取指定路径的记忆内容
     */
    @GetMapping("/get")
    public Result<Map<String, Object>> getMemory(@RequestParam String directory,
                                                 @RequestParam(required = false) String userId,
                                                 @RequestParam String path) {
        var memory = store().get(directory, effectiveUserId(userId), path);
        if (memory == null) return Result.error(404, "Memory not found");
        return Result.success(Map.of("content", memory.getContent(), "path", memory.getPath(), "updatedAt", memory.getUpdatedAt()));
    }

    /**
     * POST /memory/append — 向指定路径追加记忆内容
     */
    @PostMapping("/append")
    public Result<Map<String, Object>> appendMemory(@RequestBody MemoryWriteRequest request) {
        var memory = store().append(request.getDirectory(), "usr_default", request.getPath(), request.getContent());
        return Result.success(Map.of("path", memory.getPath(), "updatedAt", memory.getUpdatedAt()));
    }

    /**
     * POST /memory/write — 覆盖写入指定路径的记忆内容
     */
    @PostMapping("/write")
    public Result<Map<String, Object>> writeMemory(@RequestBody MemoryWriteRequest request) {
        var memory = store().write(request.getDirectory(), "usr_default", request.getPath(), request.getContent());
        return Result.success(Map.of("path", memory.getPath(), "updatedAt", memory.getUpdatedAt()));
    }

    /**
     * POST /memory/remove — 删除指定路径的记忆
     */
    @PostMapping("/remove")
    public Result<Void> removeMemory(@RequestBody Map<String, String> params) {
        store().remove(params.get("directory"), params.getOrDefault("userId", "usr_default"), params.get("path"));
        return Result.success();
    }

    /**
     * POST /memory/search — 搜索记忆内容，返回匹配结果列表
     */
    @PostMapping("/search")
    public Result<List<Object>> searchMemory(@RequestBody MemorySearchRequest request) {
        var results = store().search(
                request.getQuery(),
                request.getDirectory(),
                "usr_default",
                request.getMaxResults(),
                request.getMinScore());
        return Result.success((List<Object>) (List<?>) results);
    }

    /**
     * GET /memory/list — 列出指定目录下所有记忆路径
     */
    @GetMapping("/list")
    public Result<List<String>> listMemoryPaths(@RequestParam String directory,
                                                  @RequestParam(required = false) String userId) {
        return Result.success(store().listPaths(directory, effectiveUserId(userId)));
    }

    /**
     * POST /memory/archive — 归档指定会话的记忆数据
     */
    @PostMapping("/archive")
    public Result<Map<String, Object>> archiveMemory(@RequestBody Map<String, String> params) {
        MemoryService.INSTANCE.archiveSession(params.get("sessionId"), "usr_default", params.getOrDefault("directory", "memory"));
        return Result.success(Map.of("archived", true));
    }
}