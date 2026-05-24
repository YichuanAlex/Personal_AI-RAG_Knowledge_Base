package com.winning.ihs.agentrt.base.server;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import java.util.Map;


/**
 * Request context holder — mirrors TS RequestCtx.ts 1:1.
 *
 * ThreadLocal-based request context: sessionId, userId, providerId.
 * Methods: setCurrent(...), getCurrent(), clear()
 */
public class RequestCtx {
    /** 服务端统一日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(RequestCtx.class);

    /** 线程级请求上下文存储 */
    private static final ThreadLocal<RequestCtx> CONTEXT = new ThreadLocal<>();

    /** 当前请求关联的会话 ID */
    private String sessionId;
    /** 当前请求关联的用户 ID */
    private String userId;
    /** 当前请求关联的 Provider ID */
    private String providerId;

    public RequestCtx() {
    }

    public RequestCtx(String sessionId, String userId, String providerId) {
        this.sessionId = sessionId;
        this.userId = userId;
        this.providerId = providerId;
    }

    /**
     * Set current request context — mirrors TS RequestCtx.setCurrent(ctx).
     */
    public static void setCurrent(String sessionId, String userId, String providerId) {
        RequestCtx ctx = new RequestCtx(sessionId, userId, providerId);
        CONTEXT.set(ctx);
    }

    /**
     * Get current request context — mirrors TS RequestCtx.getCurrent().
     */
    public static RequestCtx getCurrent() {
        return CONTEXT.get();
    }

    /**
     * Clear current request context — mirrors TS RequestCtx.clear().
     */
    public static void clear() {
        CONTEXT.remove();
    }

    // ===== Getters =====

    public String getSessionId() {
        return sessionId;
    }

    public String getUserId() {
        return userId;
    }

    public String getProviderId() {
        return providerId;
    }

    // ===== Convenience static accessors =====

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


}