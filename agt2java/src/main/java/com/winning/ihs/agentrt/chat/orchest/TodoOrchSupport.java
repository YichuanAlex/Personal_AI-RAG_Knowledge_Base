package com.winning.ihs.agentrt.chat.orchest;

import com.winning.ihs.agentrt.sess.content.ExecutionIntent;
import com.winning.ihs.agentrt.sess.content.SessionTodo;
import com.winning.ihs.agentrt.sess.state.SessionStateTracker;

import java.util.List;

/** 编排器通用辅助逻辑 */
final class TodoOrchSupport {

    private TodoOrchSupport() { }

    static boolean hasRunnableTodos(String sessionId) {
        List<SessionTodo.Info> todos = SessionTodo.get(sessionId);
        if (todos == null || todos.isEmpty()) {
            return false;
        }
        for (SessionTodo.Info t : todos) {
            if (t == null) continue;
            String s = t.getStatus() != null ? t.getStatus().toLowerCase() : "pending";
            if ("pending".equals(s) || "in_progress".equals(s)) {
                return true;
            }
        }
        return false;
    }

    static ExecutionIntent.Info buildRecoveryIntent(TodoOrchContext ctx) {
        ExecutionIntent.Info recovery = ctx.intent != null ? ctx.intent : new ExecutionIntent.Info();
        recovery.setSessionId(ctx.sessionId);
        recovery.setAutoExecute(true);
        if (recovery.getTrigger() == null) {
            recovery.setTrigger(ExecutionIntent.Trigger.MANUAL);
        }
        recovery.setScope(ExecutionIntent.Scope.RESUME);
        if (recovery.getAgent() == null || recovery.getAgent().isBlank()) {
            recovery.setAgent("build");
        }
        return recovery;
    }

    static boolean allRunnableTodosCompleted(String sessionId) {
        List<SessionTodo.Info> todos = SessionTodo.get(sessionId);
        if (todos == null || todos.isEmpty()) {
            return false;
        }
        for (SessionTodo.Info t : todos) {
            if (t == null) continue;
            String s = t.getStatus() != null ? t.getStatus().toLowerCase() : "pending";
            if ("cancelled".equals(s)) continue;
            if (!"completed".equals(s) && !"complete".equals(s) && !"done".equals(s)) {
                return false;
            }
        }
        return true;
    }

    static String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }

    static boolean isSessionBusy(String sessionId) {
        SessionStateTracker tracker = SessionStateTracker.INSTANCE;
        return tracker != null && tracker.isBusy(sessionId);
    }
}
