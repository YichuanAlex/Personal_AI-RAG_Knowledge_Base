package com.winning.ihs.agentrt.chat.orchest;

import java.util.LinkedHashMap;
import java.util.Map;

/** 编排进度信息（SSE / API 对外） */
public final class TodoOrchProgress {

    private final String sessionId;
    private final TodoOrchState state;
    private final String trigger;
    private final String scope;
    private final int runTotal;
    private final int runStep;
    private final String currentTodoId;
    private final String currentContent;
    private final int sessionTodoTotal;
    private final int sessionTodoCompleted;
    private final String reason;

    public TodoOrchProgress(String sessionId, TodoOrchState state, String trigger, String scope,
                                    int runTotal, int runStep, String currentTodoId, String currentContent,
                                    int sessionTodoTotal, int sessionTodoCompleted, String reason) {
        this.sessionId = sessionId;
        this.state = state;
        this.trigger = trigger;
        this.scope = scope;
        this.runTotal = runTotal;
        this.runStep = runStep;
        this.currentTodoId = currentTodoId;
        this.currentContent = currentContent;
        this.sessionTodoTotal = sessionTodoTotal;
        this.sessionTodoCompleted = sessionTodoCompleted;
        this.reason = reason;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("sessionID", sessionId);
        m.put("state", state.name());
        m.put("trigger", trigger);
        m.put("scope", scope);
        m.put("runTotal", runTotal);
        m.put("runStep", runStep);
        m.put("currentTodoId", currentTodoId);
        m.put("currentContent", currentContent);
        m.put("sessionTodoTotal", sessionTodoTotal);
        m.put("sessionTodoCompleted", sessionTodoCompleted);
        m.put("reason", reason);
        return m;
    }
}
