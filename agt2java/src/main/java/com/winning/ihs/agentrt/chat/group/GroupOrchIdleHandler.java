package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.base.utils.Bus;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.chat.loop.LoopStateHelper;
import com.winning.ihs.agentrt.chat.orchest.TodoOrchState;
import com.winning.ihs.agentrt.chat.orchest.TodoOrchestrator;
import com.winning.ihs.agentrt.sess.state.SessionStateTracker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** idle / prompt.complete 事件订阅与群组 direct 编排推进 */
final class GroupOrchIdleHandler {

    private static final Logger log = LoggerFactory.getLogger(GroupOrchIdleHandler.class);

    private static final int MAX_IDLE_FINISH_RETRIES = 40;
    private static final long IDLE_FINISH_RETRY_MS = 250;

    private final GroupOrchContext ctx;
    private final GroupOrchCallbacks host;

    private Consumer<Bus.GlobalBusEventPayload> idleListener;
    private Consumer<Bus.GlobalBusEventPayload> promptCompleteListener;

    GroupOrchIdleHandler(GroupOrchContext ctx, GroupOrchCallbacks host) {
        this.ctx = ctx;
        this.host = host;
    }

    void subscribe() {
        idleListener = payload -> {
            Bus.EventPayload inner = payload != null ? payload.getPayload() : null;
            if (inner == null || !"session.status".equals(inner.getType())) {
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
                GroupOrchPools.scheduler.submit(this::onSessionIdle);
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
                GroupOrchPools.scheduler.submit(this::onSessionIdle);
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

    void onSessionIdleForTurnExtension() {
        onSessionIdle();
    }

    /** 恢复或 watchdog 后尽快触发 idle 协调 */
    void triggerReconcileSoon() {
        GroupOrchPools.scheduler.submit(this::onSessionIdle);
    }

    private void onSessionIdle() {
        synchronized (ctx.advanceLock) {
            if (ctx.state != GroupOrchState.RUNNING) {
                return;
            }

            GroupOrchTurn turn = GroupOrchTurn.assessTerminalTurn(ctx.sessionId);
            if (!turn.terminal()) {
                if (isSessionBusy(ctx.sessionId)) {
                    scheduleRetry();
                    return;
                }
                if (turn.messageId() != null && GroupOrchTurn.isGroupOrchSeatTurn(ctx.sessionId, turn)) {
                    ctx.reason = "seat_stalled:" + turn.finish();
                    host.finishOrchestrator(false, ctx.reason);
                    log.warn("GroupOrch stalled non-terminal seat for session {} finish={}",
                            ctx.sessionId, turn.finish());
                    return;
                }
                if (ctx.idleRetryCount < MAX_IDLE_FINISH_RETRIES) {
                    ctx.idleRetryCount++;
                    scheduleRetry();
                } else {
                    ctx.reason = "idle_timeout: seat turn not terminal";
                    host.finishOrchestrator(false, ctx.reason);
                    log.warn("GroupOrch idle without terminal assistant for session {} after {} retries",
                            ctx.sessionId, MAX_IDLE_FINISH_RETRIES);
                }
                return;
            }
            ctx.idleRetryCount = 0;

            if (turn.messageId() != null && turn.messageId().equals(ctx.lastAdvancedAssistantMessageId)) {
                log.debug("GroupOrch skip duplicate idle for session {}, messageId={}",
                        ctx.sessionId, turn.messageId());
                return;
            }

            if (!GroupOrchTurn.isGroupOrchSeatTurn(ctx.sessionId, turn)) {
                if (isSessionBusy(ctx.sessionId)) {
                    scheduleRetry();
                    return;
                }
                log.debug("GroupOrch skip non-seat idle for session {}, messageId={}",
                        ctx.sessionId, turn.messageId());
                return;
            }

            String finish = turn.finish();
            if (!LoopStateHelper.isTerminalAssistantFinish(finish)) {
                ctx.reason = "seat_aborted";
                host.finishOrchestrator(false, ctx.reason);
                return;
            }

            if (shouldDeferForTodo(ctx.sessionId)) {
                scheduleRetry();
                return;
            }

            GroupSpeechContext.unregister(ctx.sessionId);
            ctx.activeSeatId = null;
            ctx.lastAdvancedAssistantMessageId = turn.messageId();
            ctx.runIndex++;
            GroupOrchPersistence.persist(ctx);

            if (ctx.runQueue == null || ctx.runIndex >= ctx.runQueue.size()) {
                host.finishOrchestrator(true, "all_seats_completed");
                return;
            }

            GroupOrchPools.scheduler.submit(host::advanceToNext);
        }
    }

    private void scheduleRetry() {
        GroupOrchPools.scheduler.schedule(this::onSessionIdle, IDLE_FINISH_RETRY_MS, TimeUnit.MILLISECONDS);
    }

    private static boolean isSessionBusy(String sessionId) {
        return SessionStateTracker.INSTANCE != null && SessionStateTracker.INSTANCE.isBusy(sessionId);
    }

    private static boolean shouldDeferForTodo(String sessionId) {
        if (GroupTodoGate.hasPendingAgentTodoAutoExecute(sessionId)) {
            return true;
        }
        return TodoOrchestrator.forSession(sessionId).getState() == TodoOrchState.RUNNING;
    }
}
