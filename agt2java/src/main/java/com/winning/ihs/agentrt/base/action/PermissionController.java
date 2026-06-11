package com.winning.ihs.agentrt.base.action;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.model.Result;
import com.winning.ihs.agentrt.base.service.PermissionService;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 权限审批路由 — 对齐 TS permiss segment。
 *
 * 提供待审批权限请求的查询、回复（允许/拒绝）及创建端点。
 * 当 Agent 工具需要人工审批时，由 PromptService 调用 createRequest 发起审批请求。
 */
@RestController
@RequestMapping("/permiss")
public class PermissionController {
    /** 服务端统一日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(PermissionController.class);


    // 待处理的权限请求表（toolName → request details）
    private final Map<String, Map<String, Object>> pendingRequests = new ConcurrentHashMap<>();

    /**
     * GET /permiss — 获取所有待审批的权限请求
     */
    @GetMapping
    public Result<Map<String, Object>> listPending() {
        return Result.success(Map.of("pending", pendingRequests));
    }

    /**
     * POST /permiss/{requestID}/reply — 回复权限审批请求（allow 或 deny）
     */
    @PostMapping("/{requestID}/reply")
    public Result<Void> reply(@PathVariable String requestID,
                              @RequestBody Map<String, String> body) {
        String action = body.get("action"); // "allow" 或 "deny"
        log.info("Permission reply for {}: {}", requestID, action);
        Map<String, Object> request = pendingRequests.remove(requestID);
        if (request != null) {
            // Store the reply for the PromptService to pick up
            PermissionService.INSTANCE.recordReply(requestID, action, body.get("reason"));
        }
        return Result.success();
    }

    /**
     * 创建待审批权限请求（由 PromptService 在工具需人工审批时调用）
     */
    public String createRequest(String toolName, String toolInput, String sessionId) {
        String requestId = "perm_" + System.nanoTime();
        pendingRequests.put(requestId, Map.of(
                "toolName", toolName,
                "toolInput", toolInput,
                "sessionId", sessionId,
                "createdAt", System.currentTimeMillis()
        ));
        return requestId;
    }

    /** 获取全部待审批请求映射表 */
    public Map<String, Map<String, Object>> getPendingRequests() { return pendingRequests; }
}