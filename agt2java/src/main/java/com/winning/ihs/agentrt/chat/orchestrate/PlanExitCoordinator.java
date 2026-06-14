package com.winning.ihs.agentrt.chat.orchestrate;

import com.winning.ihs.agentrt.sess.content.ExecutionIntent;
import com.winning.ihs.agentrt.sess.content.PlanTransitionStore;
import com.winning.ihs.agentrt.sess.content.SessionTodo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * plan_exit 自动链协调 — 供 PlanExitTool 与 TurnGuard 兜底共用。
 */
public final class PlanExitCoordinator {

    private static final Logger log = LoggerFactory.getLogger(PlanExitCoordinator.class);

    private PlanExitCoordinator() {
    }

    /** 写入 PLAN_EXIT 意图；编排器在 prompt.complete 后由 {@link OrchestratorAutoStart} 启动。 */
    public static boolean prepareAutoExit(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return false;
        }
        String origin = PlanTransitionStore.peekOriginAgent(sessionId);
        if (origin == null || origin.isBlank()) {
            return false;
        }
        if (!hasRunnableTodos(sessionId)) {
            log.debug("prepareAutoExit skipped: no runnable todos, session={}", sessionId);
            return false;
        }
        SessionTodo.promotePlanTodosToSkill(sessionId);
        ExecutionIntent.Info intent = new ExecutionIntent.Info();
        intent.setSessionId(sessionId);
        intent.setAutoExecute(true);
        intent.setTrigger(ExecutionIntent.Trigger.PLAN_EXIT);
        intent.setScope(ExecutionIntent.Scope.ALL);
        intent.setAgent(origin);
        intent.setOriginAgent(origin);
        ExecutionIntent.put(intent);
        log.info("Plan auto-exit intent prepared for session {}, origin={}", sessionId, origin);
        return true;
    }

    private static boolean hasRunnableTodos(String sessionId) {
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
}
