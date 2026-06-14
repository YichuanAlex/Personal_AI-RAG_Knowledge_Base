package com.winning.ihs.agentrt.chat.orchestrate;

import com.winning.ihs.agentrt.base.utils.Bus;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.sess.content.ExecutionIntent;
import com.winning.ihs.agentrt.sess.content.PlanTransitionStore;
import com.winning.ihs.agentrt.sess.content.SessionTodo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * 在 assistant 轮次完全结束（prompt.complete）后再启动编排器。
 *
 * 避免在 todo_add / plan_exit 工具调用中途同步 start，导致 idle 回调把「规划轮」
 * 误判为「待办执行轮」而空跑完成。
 */
@Component
public final class OrchestratorAutoStart {

    private static final Logger log = LoggerFactory.getLogger(OrchestratorAutoStart.class);

    private static final java.util.concurrent.ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "orchestrator-auto-start");
        t.setDaemon(true);
        return t;
    });

    private Consumer<Bus.GlobalBusEventPayload> promptCompleteListener;

    @PostConstruct
    void register() {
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
            if (!(sidObj instanceof String sessionId) || sessionId.isBlank()) {
                return;
            }
            EXECUTOR.submit(() -> tryAutoStart(sessionId));
        };
        GlobalBus.on("prompt.complete", promptCompleteListener);
        log.info("OrchestratorAutoStart registered on prompt.complete");
    }

    /** 供测试或非 Spring 环境手动注册 */
    static void tryAutoStart(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        ExecutionIntent.Info intent = ExecutionIntent.getUnconsumedAutoIntent(sessionId);
        if (intent == null) {
            return;
        }
        if (!hasRunnableTodos(sessionId)) {
            log.debug("AutoStart skipped for session {}: no runnable todos", sessionId);
            return;
        }

        TodoOrchestrator orchestrator = TodoOrchestrator.forSession(sessionId);
        if (orchestrator.getState() == TodoOrchestrator.State.RUNNING) {
            return;
        }

        log.info("AutoStart orchestrator for session {}, trigger={}", sessionId, intent.getTrigger());
        boolean started = orchestrator.start(intent);
        if (!started) {
            return;
        }

        if (intent.getTrigger() == ExecutionIntent.Trigger.PLAN_EXIT) {
            PlanTransitionStore.confirmConsumedAndClear(sessionId);
            String agent = intent.getAgent();
            if (agent != null && !agent.isBlank()) {
                GlobalBus.INSTANCE.broadcast("agent.switch", Map.of(
                        "type", "agent.switch",
                        "properties", Map.of(
                                "sessionID", sessionId,
                                "agent", agent
                        )));
            }
        }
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
