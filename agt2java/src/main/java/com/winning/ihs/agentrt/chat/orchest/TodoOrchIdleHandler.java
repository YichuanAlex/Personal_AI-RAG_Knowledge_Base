package com.winning.ihs.agentrt.chat.orchest;

import com.winning.ihs.agentrt.base.utils.Bus;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.core.gurad.TodoTurnGuard;
import com.winning.ihs.agentrt.sess.content.SessionTodo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** idle / prompt.complete 事件订阅与待办完成推进 */
final class TodoOrchIdleHandler {

    private static final Logger log = LoggerFactory.getLogger(TodoOrchIdleHandler.class);

    private static final int MAX_IDLE_FINISH_RETRIES = 40;
    private static final long IDLE_FINISH_RETRY_MS = 250;

    private final TodoOrchContext ctx;
    private final TodoOrchHost host;
    private final TodoOrchWatchdog watchdog;

    private Consumer<Bus.GlobalBusEventPayload> idleListener;
    private Consumer<Bus.GlobalBusEventPayload> promptCompleteListener;

    TodoOrchIdleHandler(TodoOrchContext ctx, TodoOrchHost host,
                                TodoOrchWatchdog watchdog) {
        this.ctx = ctx;
        this.host = host;
        this.watchdog = watchdog;
    }

    void subscribe() {
        idleListener = payload -> {
            Bus.EventPayload inner = payload != null ? payload.getPayload() : null;
            if (inner == null) {
                return;
            }
            if (!"session.status".equals(inner.getType())) {
                return;
            }
            Object propsObj = inner.getProperties();
            if (!(propsObj instanceof Map<?, ?>)) {
                return;
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> props = (Map<String, Object>) propsObj;
            Object statusObj = props.get("status");
            String eventSid = props.get("sessionID") instanceof String ? (String) props.get("sessionID") : "";
            if (!(statusObj instanceof Map<?, ?>)) {
                return;
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> status = (Map<String, Object>) statusObj;
            String type = status.get("type") instanceof String ? (String) status.get("type") : "";
            if ("idle".equals(type) && ctx.sessionId.equals(eventSid)) {
                TodoOrchPools.scheduler.submit(this::onSessionIdle);
            }
        };
        GlobalBus.on("session.status", idleListener);

        promptCompleteListener = payload -> {
            Bus.EventPayload inner = payload != null ? payload.getPayload() : null;
            if (inner == null || !"prompt.complete".equals(inner.getType())) {
                return;
            }
            Object propsObj = inner.getProperties();
            if (!(propsObj instanceof Map<?, ?>)) {
                return;
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> props = (Map<String, Object>) propsObj;
            Object sidObj = props.get("sessionID");
            if (sidObj instanceof String sid && ctx.sessionId.equals(sid)) {
                TodoOrchPools.scheduler.submit(this::onSessionIdle);
            }
        };
        GlobalBus.on("prompt.complete", promptCompleteListener);
    }

    void unsubscribe() {
        if (idleListener != null) {
            GlobalBus.off("session.status", idleListener);
            idleListener = null;
        }
        if (promptCompleteListener != null) {
            GlobalBus.off("prompt.complete", promptCompleteListener);
            promptCompleteListener = null;
        }
    }

    private void onSessionIdle() {
        synchronized (ctx.advanceLock) {
            if (ctx.state != TodoOrchState.RUNNING) {
                return;
            }

            TodoOrchTurn turn = TodoOrchTurn.assessTerminalTurn(ctx.sessionId);
            if (!turn.terminal()) {
                if (TodoOrchSupport.isSessionBusy(ctx.sessionId)) {
                    TodoOrchPools.scheduler.schedule(this::onSessionIdle, IDLE_FINISH_RETRY_MS, TimeUnit.MILLISECONDS);
                    return;
                }
                if (ctx.idleRetryCount < MAX_IDLE_FINISH_RETRIES) {
                    ctx.idleRetryCount++;
                    TodoOrchPools.scheduler.schedule(this::onSessionIdle, IDLE_FINISH_RETRY_MS, TimeUnit.MILLISECONDS);
                } else {
                    host.pauseOrchestrator("idle_timeout: assistant turn not terminal");
                    log.warn("Orchestrator idle without terminal assistant for session {} after {} retries",
                            ctx.sessionId, MAX_IDLE_FINISH_RETRIES);
                }
                return;
            }
            ctx.idleRetryCount = 0;

            if (turn.messageId() != null && turn.messageId().equals(ctx.lastAdvancedAssistantMessageId)) {
                log.debug("Orchestrator skip duplicate idle for session {}, messageId={}",
                        ctx.sessionId, turn.messageId());
                return;
            }

            if (!TodoOrchTurn.isOrchestratorExecutionTurn(ctx.sessionId, turn)) {
                if (TodoOrchSupport.isSessionBusy(ctx.sessionId)) {
                    TodoOrchPools.scheduler.schedule(this::onSessionIdle, IDLE_FINISH_RETRY_MS, TimeUnit.MILLISECONDS);
                    return;
                }
                log.debug("Orchestrator skip non-execution idle for session {}, messageId={}",
                        ctx.sessionId, turn.messageId());
                return;
            }

            String finish = turn.finish();
            if (!TodoTurnGuard.isSuccessfulExecutionFinish(finish, false)) {
                ctx.reason = "todo_aborted: " + (ctx.runIndex >= 0 && ctx.runIndex < ctx.runQueue.size()
                        ? ctx.runQueue.get(ctx.runIndex).getContent() : "");
                log.warn("Orchestrator paused (todo_aborted) for session {} at runIndex {}, finish={}",
                        ctx.sessionId, ctx.runIndex, finish);
                host.pauseOrchestrator(ctx.reason);
                return;
            }

            String lastText = turn.text();
            if (TodoRunQueue.needsUserClarification(lastText)) {
                ctx.reason = "clarification_needed: " + TodoOrchSupport.truncate(lastText, 80);
                log.info("Orchestrator paused (clarification_needed) for session {} at runIndex {}",
                        ctx.sessionId, ctx.runIndex);
                host.pauseOrchestrator(ctx.reason);
                return;
            }

            if (ctx.runIndex >= 0 && ctx.runIndex < ctx.runQueue.size()) {
                SessionTodo.Info current = ctx.runQueue.get(ctx.runIndex);
                if (current != null && current.getId() != null) {
                    SessionTodo.UpdateResult completed = SessionTodo.updateStatusById(
                            ctx.sessionId, current.getId(), "completed");
                    if (!completed.isOk()) {
                        ctx.reason = "mark_completed_failed: " + completed.getError();
                        log.warn("Orchestrator failed to mark todo completed for session {}: {}",
                                ctx.sessionId, completed.getError());
                        host.pauseOrchestrator(ctx.reason);
                        return;
                    }
                }
            }

            ctx.lastAdvancedAssistantMessageId = turn.messageId();
            ctx.runIndex++;
            ctx.lastProgressAt = System.currentTimeMillis();
            if (ctx.runIndex >= ctx.runQueue.size()) {
                host.finishOrchestrator(true, "all_completed");
                return;
            }

            TodoOrchPools.scheduler.submit(host::advanceToNext);
        }
    }
}
