package com.winning.ihs.agentrt.base.service;

import org.springframework.stereotype.Service;

import java.util.List;

/**
    * 权限服务门面 — 组合 PermissionEvaluationService + PermissionRequestManager，委托调用
 */
@Service
public class PermissionService {

    /** 全局静态实例 */
    public static volatile PermissionService INSTANCE;

    private final PermissionEvaluationService evaluationService; // 权限评估服务
    private final PermissionRequestManager requestManager; // 权限请求管理器

    /** 构造方法：注入权限评估服务和请求管理器 */
    public PermissionService(PermissionEvaluationService evaluationService, PermissionRequestManager requestManager) {
        this.evaluationService = evaluationService;
        this.requestManager = requestManager;
        INSTANCE = this;
    }

    // ===== 委托给 PermissionEvaluationService =====

    public PermissionEvaluationService.PermissionResult evaluate(String toolName, String action) {
        return evaluationService.evaluate(toolName, action);
    }

    public PermissionEvaluationService.PermissionResult evaluateGlobalOnly(String toolName, String action) {
        return evaluationService.evaluateGlobalOnly(toolName, action);
    }

    public PermissionEvaluationService.PermissionResult evaluateBash(String command) {
        return evaluationService.evaluateBash(command);
    }

    public PermissionEvaluationService.PermissionResult evaluateEdit(String filePath) {
        return evaluationService.evaluateEdit(filePath);
    }

    public PermissionEvaluationService.PermissionResult evaluateExtDir(String directoryPath) {
        return evaluationService.evaluateExtDir(directoryPath);
    }

    // ===== 委托给 PermissionRequestManager =====

    public void createRequest(String requestId, String toolName, String action, String sessionId) {
        requestManager.createRequest(requestId, toolName, action, sessionId);
    }

    public void recordReply(String requestId, String action, String reason) {
        requestManager.recordReply(requestId, action, reason);
    }

    public String getReply(String requestId) {
        return requestManager.getReply(requestId);
    }

    public List<PermissionRequestManager.PermissionRequest> listPending() {
        return requestManager.listPending();
    }

    public PermissionRequestManager.PermissionRequest getPending(String requestId) {
        return requestManager.getPending(requestId);
    }
}