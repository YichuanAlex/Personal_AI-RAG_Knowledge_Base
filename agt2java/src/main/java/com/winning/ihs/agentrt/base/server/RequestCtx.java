package com.winning.ihs.agentrt.base.server;

import com.winning.ihs.agentrt.asset.space.WorkspaceRef;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;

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
    private String userCode;
    private String providerId;
    private String workspaceScope;
    private WorkspaceRef dgSpaceRef;
    private Path skillReadRoot;
    /** 前端 ?directory= 传入的会话目录，不随数字空间 agent 绑定而改变 */
    private String sessionDirectory;
    /** 是否允许工具挂起 loop 等人机交互；自动化任务为 false */
    private boolean allowSuspend = true;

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

    public static void setDgSpaceRef(WorkspaceRef ref) {
        RequestCtx ctx = getCurrent();
        if (ctx != null) {
            ctx.dgSpaceRef = ref;
        }
    }

    public static WorkspaceRef currentDgSpaceRef() {
        RequestCtx ctx = getCurrent();
        return ctx != null ? ctx.dgSpaceRef : null;
    }

    public static Path currentMaterialsRoot() {
        WorkspaceRef ref = currentDgSpaceRef();
        return ref != null ? ref.materialsRoot() : null;
    }

    public static void setSkillReadRoot(Path skillReadRoot) {
        RequestCtx ctx = getCurrent();
        if (ctx != null) {
            ctx.skillReadRoot = skillReadRoot;
        }
    }

    public static Path currentSkillReadRoot() {
        RequestCtx ctx = getCurrent();
        return ctx != null ? ctx.skillReadRoot : null;
    }

    /** 在绑定数字空间 agent 前调用，保存前端会话目录（如 wspace）。 */
    public static void captureSessionDirectory() {
        RequestCtx ctx = getCurrent();
        if (ctx == null) {
            return;
        }
        String fromInstance = com.winning.ihs.agentrt.core.project.InstanceContext.get();
        if (fromInstance != null && !fromInstance.isBlank()) {
            ctx.sessionDirectory = fromInstance.trim();
        }
    }

    /** 绑定数字空间前由 {@link #captureSessionDirectory()} 保存的前端会话目录；不含 InstanceContext 回退。 */
    public static String capturedSessionDirectory() {
        RequestCtx ctx = getCurrent();
        if (ctx != null && ctx.sessionDirectory != null && !ctx.sessionDirectory.isBlank()) {
            return ctx.sessionDirectory.trim();
        }
        return null;
    }

    public static String sessionDirectory() {
        RequestCtx ctx = getCurrent();
        if (ctx != null && ctx.sessionDirectory != null && !ctx.sessionDirectory.isBlank()) {
            return ctx.sessionDirectory;
        }
        return com.winning.ihs.agentrt.core.project.InstanceContext.get();
    }

    public static RequestCtx getCurrent() {
        return CONTEXT.get();
    }

    public static void clear() {
        CONTEXT.remove();
    }

    public static void setAllowSuspend(boolean allowSuspend) {
        RequestCtx ctx = getCurrent();
        if (ctx != null) {
            ctx.allowSuspend = allowSuspend;
        }
    }

    /** 缺省或未设上下文时允许挂起（正常聊天）。 */
    public static boolean isAllowSuspend() {
        RequestCtx ctx = getCurrent();
        return ctx == null || ctx.allowSuspend;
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

    public static void setUserCode(String userCode) {
        RequestCtx ctx = getCurrent();
        if (ctx != null) {
            ctx.userCode = userCode;
        }
    }

    public static String currentUserCode() {
        RequestCtx ctx = getCurrent();
        return ctx != null ? ctx.userCode : null;
    }

    /** 在 ThreadLocal 中设置上下文后执行 action，完成后自动清理。 */
    public static void runWithContext(String sessionId, String userId, String providerId, Runnable action) {
        runWithContext(sessionId, userId, providerId, null, action);
    }

    /** 异步 worker 线程需显式传入 HTTP 线程已解析的 userCode（如 doppel 目录名）。 */
    public static void runWithContext(String sessionId, String userId, String providerId,
                                     String userCode, Runnable action) {
        setCurrent(sessionId, userId, providerId);
        if (userCode != null && !userCode.isBlank()) {
            setUserCode(userCode.trim());
        }
        try {
            action.run();
        } finally {
            clear();
        }
    }

    /** 返回当前线程的 RequestCtx 实例引用（用于跨线程快照传递）；无则 null。 */
    public static RequestCtx snapshot() {
        return CONTEXT.get();
    }

    /**
     * 在当前线程注入给定 RequestCtx 实例后执行 action，完成后清理本线程 ThreadLocal。
     * <p>用于工具看门狗子线程继承主线程的 RequestCtx（含 sessionDirectory/dgSpaceRef 等），
     * 避免子线程 {@code getCurrent()} 为 null 导致 sessionDirectory 回退到 InstanceContext
     * 而指向错误的 dgspace agent 目录。{@code finally} 仅 {@code remove} 本线程引用，
     * 不影响主线程（共享同一实例，主线程 join 等待期间无并发访问）。
     */
    public static void runWithSnapshot(RequestCtx snapshot, Runnable action) {
        if (snapshot == null) {
            action.run();
            return;
        }
        CONTEXT.set(snapshot);
        try {
            action.run();
        } finally {
            CONTEXT.remove();
        }
    }
}
