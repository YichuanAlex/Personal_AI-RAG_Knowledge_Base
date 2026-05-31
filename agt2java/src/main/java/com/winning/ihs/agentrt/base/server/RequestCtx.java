package com.winning.ihs.agentrt.base.server;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Request context holder — mirrors TS RequestCtx.ts 1:1。
 * <p>
 * ThreadLocal：sessionId、userId、providerId、workspaceScope（每轮 prompt 刷新，不固化到 session）。
 */
public class RequestCtx {
    private static final Logger log = LoggerFactory.getLogger(RequestCtx.class);
    private static final ThreadLocal<RequestCtx> CONTEXT = new ThreadLocal<>();

    private String sessionId;
    private String userId;
    private String providerId;
    private String workspaceScope;

    public RequestCtx() {
    }

    public RequestCtx(String sessionId, String userId, String providerId) {
        this(sessionId, userId, providerId, null);
    }

    public RequestCtx(String sessionId, String userId, String providerId, String workspaceScope) {
        this.sessionId = sessionId;
        this.userId = userId;
        this.providerId = providerId;
        this.workspaceScope = workspaceScope;
    }

    public static void setCurrent(String sessionId, String userId, String providerId) {
        setCurrent(sessionId, userId, providerId, null);
    }

    public static void setCurrent(String sessionId, String userId, String providerId, String workspaceScope) {
        RequestCtx ctx = getCurrent();
        if (ctx != null) {
            ctx.sessionId = sessionId;
            ctx.userId = userId;
            ctx.providerId = providerId;
            ctx.workspaceScope = workspaceScope;
        } else {
            CONTEXT.set(new RequestCtx(sessionId, userId, providerId, workspaceScope));
        }
    }

    public static void setWorkspaceScope(String workspaceScope) {
        RequestCtx ctx = getCurrent();
        if (ctx != null) {
            ctx.workspaceScope = workspaceScope;
        }
    }

    public static RequestCtx getCurrent() {
        return CONTEXT.get();
    }

    public static void clear() {
        CONTEXT.remove();
    }

    public String getSessionId() {
        return sessionId;
    }

    public String getUserId() {
        return userId;
    }

    public String getProviderId() {
        return providerId;
    }

    public String getWorkspaceScope() {
        return workspaceScope;
    }

    public static String currentSessionId() {
        RequestCtx ctx = getCurrent();
        return ctx != null ? ctx.sessionId : null;
    }

    public static String currentUserId() {
        RequestCtx ctx = getCurrent();
        return ctx != null ? ctx.userId : null;
    }

    public static String currentProviderId() {
        RequestCtx ctx = getCurrent();
        return ctx != null ? ctx.providerId : null;
    }

    public static String currentWorkspaceScope() {
        RequestCtx ctx = getCurrent();
        return ctx != null ? ctx.workspaceScope : null;
    }
}
