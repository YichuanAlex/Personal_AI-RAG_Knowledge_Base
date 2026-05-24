package com.winning.ihs.agentrt.sess.state;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.sess.content.SessionTodo;
import com.winning.ihs.agentrt.sess.content.TodoExecutionTracker;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 会话状态跟踪器 — 跟踪各会话的忙碌/空闲状态，并通过 SSE 推送状态变更事件到前端。
 * 前端 WorkingModel 据此驱动打字机动画等交互效果。
 */
// 会话状态跟踪器，跟踪各会话的忙碌/空闲状态，并通过 SSE 推送状态变更事件到前端
@Component
public class SessionStateTracker {

    public SessionStateTracker() { INSTANCE = this; }
    public static volatile SessionStateTracker INSTANCE; // 全局单例引用
    private static final Logger log = LoggerFactory.getLogger(SessionStateTracker.class); // 日志记录器

    // 内存存储：会话标识 -> 提示状态
    private final Map<String, PromptState> sessionStates = new ConcurrentHashMap<>();

    // 开始会话处理：标记为忙碌状态，推送 busy 事件到前端
    public PromptState start(String sessionId) {
        PromptState state = new PromptState();
        state.busy = true;
        state.startedAt = System.currentTimeMillis();
        sessionStates.put(sessionId, state);
        log.info("Session {} is now busy", sessionId);

        // 推送 session.status SSE 事件 → 前端 WorkingModel 据此驱动打字机动画
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("sessionID", sessionId);
        properties.put("status", Map.of("type", "busy"));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("type", "session.status");
        data.put("properties", properties);
        GlobalBus.INSTANCE.broadcast("session.status", data);

        return state;
    }

    // 结束会话处理：标记为空闲状态，推送 idle 事件到前端
    public void finish(String sessionId) {
        PromptState state = sessionStates.remove(sessionId);
        if (state != null) {
            state.busy = false;
            log.info("Session {} is now idle", sessionId);
        }
        // 清除待办执行标记（全部执行结束）
        TodoExecutionTracker.finalizeOnSessionIdle(sessionId);
        SessionTodo.setExecutingTodos(sessionId, false);

        // 推送 session.status SSE 事件 → 前端 WorkingModel 据此结束打字机状态
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("sessionID", sessionId);
        properties.put("status", Map.of("type", "idle"));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("type", "session.status");
        data.put("properties", properties);
        GlobalBus.INSTANCE.broadcast("session.status", data);
    }

    // 判断指定会话是否正在处理请求（忙碌状态）
    public boolean isBusy(String sessionId) {
        PromptState state = sessionStates.get(sessionId);
        return state != null && state.busy;
    }

    // 获取所有会话的忙碌/空闲状态映射
    public Map<String, Boolean> getAllStatus() {
        Map<String, Boolean> result = new ConcurrentHashMap<>();
        sessionStates.forEach((id, state) -> result.put(id, state.busy));
        return result;
    }

    // 提示状态内部类，记录单个会话的当前处理状态信息
    public static class PromptState {
        private boolean busy = false; // 是否正在处理请求
        private long startedAt; // 处理开始时间戳
        private String currentModel; // 当前使用的模型标识
        private String currentAgent; // 当前使用的代理标识
    

        public PromptState() { }

        public PromptState(boolean busy) {
            this.busy = busy;
        }

        public boolean isBusy() { return busy; }
        public void setBusy(boolean busy) { this.busy = busy; }
        public long getStartedAt() { return startedAt; }
        public void setStartedAt(long startedAt) { this.startedAt = startedAt; }
        public String getCurrentModel() { return currentModel; }
        public void setCurrentModel(String currentModel) { this.currentModel = currentModel; }
        public String getCurrentAgent() { return currentAgent; }
        public void setCurrentAgent(String currentAgent) { this.currentAgent = currentAgent; }
    }

    // 获取所有会话状态的映射
    public Map<String, PromptState> getSessionStates() { return sessionStates; }
}
