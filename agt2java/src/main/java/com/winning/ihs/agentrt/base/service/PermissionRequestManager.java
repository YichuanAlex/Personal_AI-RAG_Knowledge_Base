package com.winning.ihs.agentrt.base.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 权限请求管理器 — 人在回路(Human-in-the-loop)审批管理。
 * 镜像 TS 的 PermissionRequest/Reply 机制。
 */
@Service
public class PermissionRequestManager {

    /** Spring 构造后设置静态实例 */
    /** Spring 构造后设置静态实例 */
    public PermissionRequestManager() { INSTANCE = this; }
    /** 全局静态实例 */
    public static volatile PermissionRequestManager INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(PermissionRequestManager.class);

    private final Map<String, PermissionRequest> pendingRequests = new ConcurrentHashMap<>(); // 等待审批的请求
    private final Map<String, String> replies = new ConcurrentHashMap<>(); // 已回复的请求

    /** 创建权限审批请求 */
    public void createRequest(String requestId, String toolName, String action, String sessionId) {
        PermissionRequest request = new PermissionRequest(requestId, toolName, action, sessionId);
        pendingRequests.put(requestId, request);
        log.info("Permission request created: {} for tool={} action={}", requestId, toolName, action);
    }

    /** 记录审批回复 */
    public void recordReply(String requestId, String action, String reason) {
        replies.put(requestId, action);
        pendingRequests.remove(requestId);
        log.info("Permission reply recorded: {} -> {}", requestId, action);
    }

    /** 获取审批回复（取出后移除） */
    public String getReply(String requestId) {
        return replies.remove(requestId);
    }

    /** 列出所有等待审批的请求 */
    public List<PermissionRequest> listPending() {
        return new ArrayList<>(pendingRequests.values());
    }

    /** 获取指定等待审批的请求 */
    public PermissionRequest getPending(String requestId) {
        return pendingRequests.get(requestId);
    }

    // ===== 权限请求模型 =====

    /** 权限审批请求数据类 */
    public static class PermissionRequest {
        private String id; // 请求 ID
        private String toolName; // 工具名
        private String action; // 操作
        private String sessionId; // session ID
        private long createdAt; // 创建时间戳

        public PermissionRequest(String id, String toolName, String action, String sessionId) {
            this.id = id;
            this.toolName = toolName;
            this.action = action;
            this.sessionId = sessionId;
            this.createdAt = System.currentTimeMillis();
        }

        public String getId() { return id; }
        public String getToolName() { return toolName; }
        public String getAction() { return action; }
        public String getSessionId() { return sessionId; }
        public long getCreatedAt() { return createdAt; }
    }
}