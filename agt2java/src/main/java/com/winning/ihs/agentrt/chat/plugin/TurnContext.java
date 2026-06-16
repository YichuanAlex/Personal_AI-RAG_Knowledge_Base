package com.winning.ihs.agentrt.chat.plugin;

import com.winning.ihs.agentrt.chat.handler.AfterLoopResult;
import com.winning.ihs.agentrt.chat.input.SessionProcessInput;
import com.winning.ihs.agentrt.chat.state.ProcessorContext;
import org.springframework.ai.chat.messages.Message;

import java.util.HashMap;
import java.util.Map;

/** 轮次扩展共享上下文 */
public final class TurnContext {

    private final ProcessorContext processorCtx;
    private final SessionProcessInput processInput;
    private final String sessionId;
    private final String agentName;
    private final String userText;
    private final AfterLoopResult afterLoopResult;
    private final Map<String, Object> state = new HashMap<>();

    private TurnContext(
            ProcessorContext processorCtx,
            SessionProcessInput processInput,
            String agentName,
            String userText,
            AfterLoopResult afterLoopResult) {
        this.processorCtx = processorCtx;
        this.processInput = processInput;
        this.sessionId = processorCtx != null ? processorCtx.getSessionID() : "";
        this.agentName = agentName;
        this.userText = userText != null ? userText : "";
        this.afterLoopResult = afterLoopResult;
    }

    public static TurnContext forSession(
            ProcessorContext processorCtx,
            SessionProcessInput processInput,
            String agentName,
            String userText) {
        return new TurnContext(processorCtx, processInput, agentName, userText, null);
    }

    public static TurnContext forPostTurn(
            ProcessorContext processorCtx,
            SessionProcessInput processInput,
            String agentName,
            String userText,
            AfterLoopResult afterLoopResult) {
        return new TurnContext(processorCtx, processInput, agentName, userText, afterLoopResult);
    }

    public ProcessorContext processorCtx() { return processorCtx; }
    public SessionProcessInput processInput() { return processInput; }
    public String sessionId() { return sessionId; }
    public String agentName() { return agentName; }
    public String userText() { return userText; }
    public AfterLoopResult afterLoopResult() { return afterLoopResult; }

    public boolean isSuspended() {
        return processorCtx != null && processorCtx.isSuspended();
    }

    public int nudgeCount(String key) {
        Object value = state.get(key);
        return value instanceof Integer i ? i : 0;
    }

    public int incrementNudgeCount(String key) {
        int next = nudgeCount(key) + 1;
        state.put(key, next);
        return next;
    }

    @SuppressWarnings("unchecked")
    public <T> T getState(String key, Class<T> type) {
        Object value = state.get(key);
        if (value == null) {
            return null;
        }
        return type.isInstance(value) ? (T) value : null;
    }

    public void putState(String key, Object value) {
        state.put(key, value);
    }

    public void setNudge(Message nudge) {
        if (processorCtx != null) {
            processorCtx.setNudgeMessage(nudge);
        }
    }

    public void clearFinish() {
        if (processorCtx != null && processorCtx.getAssistantMessage() != null) {
            processorCtx.getAssistantMessage().getInfo().setFinish(null);
        }
    }

    public void setFinish(String finish) {
        if (processorCtx != null && processorCtx.getAssistantMessage() != null) {
            processorCtx.getAssistantMessage().getInfo().setFinish(finish);
        }
    }

    public String effectivePlanUserText() {
        String enterRequest = com.winning.ihs.agentrt.sess.content.PlanTransitionStore.peekEnterRequest(sessionId);
        if (enterRequest != null && !enterRequest.isBlank()) {
            return enterRequest;
        }
        return userText;
    }

    public boolean enteredViaPlanEnter() {
        String origin = com.winning.ihs.agentrt.sess.content.PlanTransitionStore.peekOriginAgent(sessionId);
        return origin != null && !origin.isBlank();
    }

    public String lang() {
        String lang = com.winning.ihs.agentrt.core.config.AgentRTProp.INSTANCE.getLanguage();
        return lang == null ? "en" : lang;
    }
}
