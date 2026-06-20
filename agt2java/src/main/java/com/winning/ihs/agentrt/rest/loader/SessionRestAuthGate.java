package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.connector.SessionConnectorPreference;
import com.winning.ihs.agentrt.core.connector.WorkspaceRestService;

/**
 * 判断当前会话是否可向 LLM 暴露 REST 工具。
 * 必须：rest.enabled + catalog 存在 + 已选择 REST 连接器 + 该 session 已登录（内存 cache）。
 */
public final class SessionRestAuthGate {

    /** 测试专用 — 覆盖当前会话 REST 可用性，避免单测依赖完整登录链路。 */
    private static volatile Boolean testOverrideRestAvailable;

    private SessionRestAuthGate() {}

    public static void setRestAvailableOverrideForTest(Boolean available) {
        testOverrideRestAvailable = available;
    }

    public static void clearRestAvailableOverrideForTest() {
        testOverrideRestAvailable = null;
    }

    public static boolean isRestAvailableForSession(String sessionId) {
        if (!AgentRTProp.INSTANCE.getRest().isEnabled()) {
            return false;
        }
        if (RestToolService.INSTANCE == null || !RestToolService.INSTANCE.isCatalogPresent()) {
            return false;
        }
        if (sessionId == null || sessionId.isBlank()) {
            return false;
        }
        WorkspaceRestService ws = WorkspaceRestService.INSTANCE;
        if (ws != null) {
            ws.syncCurrentWorkspaceToSession(sessionId);
            if (!ws.hasActiveConnector(WorkspaceRestService.currentWorkspaceKey())) {
                return false;
            }
        } else if (!SessionConnectorPreference.isRestConnectorActive(sessionId)) {
            return false;
        }
        SessionRestAuthService svc = SessionRestAuthService.INSTANCE;
        if (svc == null) {
            return false;
        }
        SessionRestAuthContext ctx = svc.ensureFresh(sessionId);
        return ctx != null && ctx.hasValidAuth();
    }

    public static boolean isRestAvailableForCurrentSession() {
        if (testOverrideRestAvailable != null) {
            return testOverrideRestAvailable;
        }
        return isRestAvailableForSession(RequestCtx.currentSessionId());
    }

    public static SessionRestAuthContext currentContext() {
        String sessionId = RequestCtx.currentSessionId();
        if (sessionId == null || sessionId.isBlank() || SessionRestAuthService.INSTANCE == null) {
            return null;
        }
        return SessionRestAuthService.INSTANCE.ensureFresh(sessionId);
    }
}
