package com.winning.ihs.agentrt.core.acproto;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;



import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;

/**
 * Session lifecycle management for ACP — mirrors TS agent/acproto/AcprotoSessionLifecycle.ts.
 * Tracks the lifecycle state of ACP sessions: creation, pause, resume, and closure.
 */
public class AcprotoSessionLifecycle {

    public AcprotoSessionLifecycle() { INSTANCE = this; } // 构造时设置全局单例
    public static volatile AcprotoSessionLifecycle INSTANCE; // 全局单例实例
    private static final Logger log = LoggerFactory.getLogger(AcprotoSessionLifecycle.class); // 日志记录器

    /** 会话生命周期状态枚举：创建、活跃、暂停、关闭 */
    private enum LifecycleState {
        CREATED, ACTIVE, PAUSED, CLOSED
    }

    private final ConcurrentHashMap<String, LifecycleState> sessionStates = new ConcurrentHashMap<>(); // 会话ID→状态映射

    /** 为指定智能体创建新的 ACP 会话
     * @param agent ACP 智能体定义
     * @return 新会话ID */
    public String createSession(AcprotoAgent agent) {
        String sessionId = AcprotoUtils.generateSessionId();
        sessionStates.put(sessionId, LifecycleState.CREATED);
        log.info("Created ACP session {} for agent {}", sessionId, agent.getName());
        return sessionId;
    }

    /** 关闭 ACP 会话，将其从跟踪中移除
     * @param sessionId 要关闭的会话ID */
    public void closeSession(String sessionId) {
        LifecycleState previous = sessionStates.remove(sessionId);
        if (previous != null) {
            log.info("Closed ACP session {} (previous state: {})", sessionId, previous);
        } else {
            log.warn("Attempted to close unknown ACP session {}", sessionId);
        }
    }

    /** 暂停活跃的 ACP 会话
     * @param sessionId 要暂停的会话ID */
    public void pauseSession(String sessionId) {
        LifecycleState state = sessionStates.get(sessionId);
        if (state == LifecycleState.ACTIVE) {
            sessionStates.put(sessionId, LifecycleState.PAUSED);
            log.info("Paused ACP session {}", sessionId);
        } else {
            log.warn("Cannot pause session {} — current state: {}", sessionId, state);
        }
    }

    /** 恢复暂停的 ACP 会话
     * @param sessionId 要恢复的会话ID */
    public void resumeSession(String sessionId) {
        LifecycleState state = sessionStates.get(sessionId);
        if (state == LifecycleState.PAUSED) {
            sessionStates.put(sessionId, LifecycleState.ACTIVE);
            log.info("Resumed ACP session {}", sessionId);
        } else {
            log.warn("Cannot resume session {} — current state: {}", sessionId, state);
        }
    }

    public ConcurrentHashMap<String, LifecycleState> getSessionStates() { return sessionStates; }
}