package com.winning.ihs.agentrt.sess.state;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.utils.Bus;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.base.service.SessionService;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 会话状态跟踪器 — 跟踪各会话的忙碌/空闲状态，并通过 SSE 推送状态变更事件到前端。
 * 前端 WorkingModel 据此驱动打字机动画等交互效果。
 *
 * <p>状态变更同步持久化到数据库 Session.status 字段：</p>
 * <ul>
 *   <li>start → ACTIVE(1) — 会话忙碌</li>
 *   <li>finish → IDLE(0) — 会话空闲</li>
 * </ul>
 */
@Component
public class SessionStateTracker {

    public SessionStateTracker() { INSTANCE = this; }
    public static volatile SessionStateTracker INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(SessionStateTracker.class);

    private final Map<String, PromptState> sessionStates = new ConcurrentHashMap<>();

    /** 开始会话处理：标记为忙碌状态，持久化 ACTIVE，推送 busy 事件 */
    public PromptState start(String sessionId) {
        PromptState state = new PromptState();
        state.busy = true;
        state.startedAt = System.currentTimeMillis();
        sessionStates.put(sessionId, state);
        log.info("Session {} is now busy", sessionId);

        // 持久化 ACTIVE 状态到数据库
        SessionService.INSTANCE.updateStatus(sessionId, SessionStatus.ACTIVE.getCode());

        // 推送 session.status SSE 事件 → 前端 WorkingModel 据此驱动打字机动画
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("sessionID", sessionId);
        properties.put("status", Map.of("type", "busy"));
        emitSessionStatus(properties);

        return state;
    }

    /** 结束会话处理：标记为空闲状态，持久化 IDLE，推送 idle 事件 */
    public void finish(String sessionId) {
        PromptState state = sessionStates.remove(sessionId);
        if (state != null) {
            state.busy = false;
            log.info("Session {} is now idle", sessionId);
        }

        // 持久化 IDLE 状态到数据库
        SessionService.INSTANCE.updateStatus(sessionId, SessionStatus.IDLE.getCode());

        // 推送 session.status SSE 事件 → 前端 WorkingModel 据此结束打字机状态
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("sessionID", sessionId);
        properties.put("status", Map.of("type", "idle"));
        emitSessionStatus(properties);
    }

    /** SSE + 进程内 listener 统一走 emit，避免只 broadcast 导致编排器收不到 idle */
    private static void emitSessionStatus(Map<String, Object> properties) {
        Bus.EventPayload payload = new Bus.EventPayload("session.status", properties);
        GlobalBus.emit("session.status", new Bus.GlobalBusEventPayload(null, payload));
    }

    public boolean isBusy(String sessionId) {
        PromptState state = sessionStates.get(sessionId);
        return state != null && state.busy;
    }

    public Map<String, Boolean> getAllStatus() {
        Map<String, Boolean> result = new ConcurrentHashMap<>();
        sessionStates.forEach((id, state) -> result.put(id, state.busy));
        return result;
    }

    public Map<String, PromptState> getSessionStates() { return sessionStates; }

    public static class PromptState {
        private boolean busy = false;
        private long startedAt;
        private String currentModel;
        private String currentAgent;

        public PromptState() { }
        public PromptState(boolean busy) { this.busy = busy; }

        public boolean isBusy() { return busy; }
        public void setBusy(boolean busy) { this.busy = busy; }
        public long getStartedAt() { return startedAt; }
        public void setStartedAt(long startedAt) { this.startedAt = startedAt; }
        public String getCurrentModel() { return currentModel; }
        public void setCurrentModel(String currentModel) { this.currentModel = currentModel; }
        public String getCurrentAgent() { return currentAgent; }
        public void setCurrentAgent(String currentAgent) { this.currentAgent = currentAgent; }
    }
}
