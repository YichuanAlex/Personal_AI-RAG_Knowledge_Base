package com.winning.ihs.agentrt.sess.state;

import com.winning.ihs.agentrt.base.utils.Bus;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.chat.compact.CompactService;
import com.winning.ihs.agentrt.chat.dispatch.AccessRecordBuilder;
import com.winning.ihs.agentrt.chat.loop.AbortControl;
import com.winning.ihs.agentrt.core.gurad.ToolGuardrail;
import com.winning.ihs.agentrt.mcp.conn.SessionMcpAuthService;
import com.winning.ihs.agentrt.rest.loader.SessionRestAuthService;
import com.winning.ihs.agentrt.sess.content.SessionTodo;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.function.Consumer;

/**
 * 会话生命周期管理器 — 在会话结束时统一清理所有按 sessionId 索引的状态。
 *
 * 项目中多个组件使用 ConcurrentHashMap<sessionId, ...> 存储会话级数据，
 * 但缺乏统一的会话结束清理触发机制。此组件在 prompt 完成后（每个轮次结束时）
 * 通过 GlobalBus "session.end" 事件触发批量清理。
 */
@Component
public class SessionLifecycleManager {

    public SessionLifecycleManager() { INSTANCE = this; }
    public static volatile SessionLifecycleManager INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(SessionLifecycleManager.class);

    private final Consumer<Bus.GlobalBusEventPayload> sessionEndListener = payload -> {
        Bus.EventPayload inner = payload.getPayload();
        if (inner == null || !"session.end".equals(inner.getType())) return;
        Object propsObj = inner.getProperties();
        if (!(propsObj instanceof Map<?, ?> props)) return;
        Object sidObj = props.get("sessionID");
        String sessionId = sidObj instanceof String s ? s : null;
        if (sessionId == null || sessionId.isBlank()) return;
        onSessionEnd(sessionId);
    };

    /** Spring 构造后注册监听器 */
    @PostConstruct
    public void init() {
        GlobalBus.on("session.end", sessionEndListener);
        log.info("SessionLifecycleManager registered on session.end");
    }

    /** Spring 销毁前移除监听器 */
    @PreDestroy
    public void destroy() {
        GlobalBus.off("session.end", sessionEndListener);
        log.info("SessionLifecycleManager unregistered from session.end");
    }

    /**
     * 会话结束清理 — 调用所有 sessionId-keyed 组件的清理方法。
     * 每个清理调用独立 try-catch，避免一个失败阻断后续清理。
     */
    void onSessionEnd(String sessionId) {
        log.info("Session end cleanup triggered for session {}", sessionId);

        // CompactService — 压缩上下文缓存
        clearSafely("CompactService", () -> {
            if (CompactService.INSTANCE != null) CompactService.INSTANCE.clearCache(sessionId);
        });

        // SessionRestAuthService — REST认证缓存 + 锁
        clearSafely("SessionRestAuthService", () -> {
            if (SessionRestAuthService.INSTANCE != null) SessionRestAuthService.INSTANCE.evict(sessionId);
        });

        // SessionMcpAuthService — MCP认证缓存
        clearSafely("SessionMcpAuthService", () -> {
            if (SessionMcpAuthService.INSTANCE != null) SessionMcpAuthService.INSTANCE.clear(sessionId);
        });

        // AbortControl — 中止标记在 MainLoop 持锁后清除；此处不清理，避免排队线程误判 abort 已撤销

        // SessionTodo SESSION_LOCKS — 会话级锁
        clearSafely("SessionTodo.LOCKS", () -> SessionTodo.removeSessionLock(sessionId));

        // ToolGuardrail — guard上下文
        clearSafely("ToolGuardrail", () -> {
            if (ToolGuardrail.INSTANCE != null) ToolGuardrail.INSTANCE.clear(sessionId);
        });

        // AccessRecordBuilder — 访问记录
        clearSafely("AccessRecordBuilder", () -> AccessRecordBuilder.clearRecords(sessionId));

        // McpHelpGate — mcp_help 门禁缓存
        clearSafely("McpHelpGate", () ->
                com.winning.ihs.agentrt.tools.mcp.McpHelpGate.clearSession(sessionId));

        clearSafely("WriteSessionState", () ->
                com.winning.ihs.agentrt.chat.handler.WriteSessionState.clear(sessionId));

        // MainLoopRunner promptStates — 主循环状态入口
        // 注意：promptStates 清理在 releaseMutex 中处理，此处不重复

        log.info("Session end cleanup completed for session {}", sessionId);
    }

    private void clearSafely(String component, Runnable action) {
        try {
            action.run();
        } catch (Exception e) {
            log.warn("Session cleanup failed for {}: {}", component, e.getMessage());
        }
    }
}
