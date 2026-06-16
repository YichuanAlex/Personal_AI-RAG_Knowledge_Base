package com.winning.ihs.agentrt.chat.orchest;

import com.winning.ihs.agentrt.base.utils.Bus;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.chat.service.ChatService;
import com.winning.ihs.agentrt.chat.loop.LoopStateHelper;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.core.gurad.TodoTurnGuard;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;
import com.winning.ihs.agentrt.sess.content.ExecutionIntent;
import com.winning.ihs.agentrt.sess.content.SessionTodo;
import com.winning.ihs.agentrt.sess.state.SessionStateTracker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/**
 * 后端待办编排器 — 每会话唯一状态机，负责队列推进。
 *
 * 状态：IDLE → RUNNING → PAUSED → COMPLETED / FAILED
 * 循环：选条 → PUT in_progress → execute → 等 idle → mark completed → 下一条
 *
 * 触发来源汇入同一引擎：
 * - MANUAL：用户手动 POST /todo/orchestrate
 * - AGENT_TODO：模型自发 todo_add 自动推进
 * - NL_AUTO / TOOL：自然语言意图或 todo_orchestrate 工具
 */
public final class TodoOrchestrator {

    private static final Logger log = LoggerFactory.getLogger(TodoOrchestrator.class);

    /** 编排器状态 */
    public enum State {
        IDLE, RUNNING, PAUSED, COMPLETED, FAILED
    }

    /** 编排进度信息 */
    public static class Progress {
        private final String sessionId;
        private final State state;
        private final String trigger;
        private final String scope;
        private final int runTotal;
        private final int runStep;
        private final String currentTodoId;
        private final String currentContent;
        private final int sessionTodoTotal;
        private final int sessionTodoCompleted;
        private final String reason;

        public Progress(String sessionId, State state, String trigger, String scope,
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

    private static final ConcurrentHashMap<String, TodoOrchestrator> INSTANCES = new ConcurrentHashMap<>();

    private final String sessionId;
    private volatile State state = State.IDLE;
    private volatile ExecutionIntent.Info intent;
    private volatile List<SessionTodo.Info> runQueue;
    private volatile int runIndex = -1;
    private volatile String reason = null;

    private Consumer<Bus.GlobalBusEventPayload> idleListener;
    private Consumer<Bus.GlobalBusEventPayload> promptCompleteListener;
    private final Object advanceLock = new Object();
    private volatile String lastAdvancedAssistantMessageId;

    private TodoOrchestrator(String sessionId) {
        this.sessionId = sessionId;
    }

    /** 获取会话级编排器实例 */
    public static TodoOrchestrator forSession(String sessionId) {
        return INSTANCES.computeIfAbsent(sessionId, TodoOrchestrator::new);
    }

    public State getState() { return state; }

    /** 获取当前进度 */
    public Progress getProgress() {
        List<SessionTodo.Info> todos = SessionTodo.get(sessionId);
        int total = todos != null ? todos.size() : 0;
        int completed = 0;
        if (todos != null) {
            for (SessionTodo.Info t : todos) {
                if (t != null && ("completed".equalsIgnoreCase(t.getStatus())
                        || "complete".equalsIgnoreCase(t.getStatus())
                        || "done".equalsIgnoreCase(t.getStatus()))) {
                    completed++;
                }
            }
        }
        String currentId = null;
        String currentContent = null;
        if (runQueue != null && runIndex >= 0 && runIndex < runQueue.size()) {
            SessionTodo.Info current = runQueue.get(runIndex);
            currentId = current != null ? current.getId() : null;
            currentContent = current != null ? current.getContent() : null;
        }

        // 顺序全跑（ALL/RESUME）时，对外进度用「会话全量待办」口径，避免 stop→resume 后
        // rebuild 把已完成项移出队列导致 runTotal/runStep 跳变（如 4/13 → 1/10）。
        // 子集执行（COUNT/RANDOM/IDS）才保留队列口径。
        ExecutionIntent.Scope scope = intent != null ? intent.getScope() : null;
        boolean fullRun = scope == null
                || scope == ExecutionIntent.Scope.ALL
                || scope == ExecutionIntent.Scope.RESUME;
        int runTotal;
        int runStep;
        if (fullRun) {
            runTotal = total;
            runStep = (state == State.COMPLETED) ? total : Math.min(completed + 1, total);
        } else {
            runTotal = runQueue != null ? runQueue.size() : 0;
            runStep = runIndex + 1;
        }

        return new Progress(
                sessionId, state,
                intent != null && intent.getTrigger() != null ? intent.getTrigger().name() : null,
                intent != null && intent.getScope() != null ? intent.getScope().name() : null,
                runTotal,
                runStep,
                currentId, currentContent,
                total, completed, reason
        );
    }

    /** 启动编排器 */
    public boolean start(ExecutionIntent.Info intent) {
        if (state == State.RUNNING) {
            log.warn("Orchestrator already running for session {}", sessionId);
            return false;
        }

        List<SessionTodo.Info> todos = SessionTodo.get(sessionId);
        if (todos == null || todos.isEmpty()) {
            log.info("No todos to orchestrate for session {}", sessionId);
            return false;
        }

        this.intent = intent;
        ExecutionIntent.put(intent);

        this.runQueue = TodoRunQueue.build(todos, intent);
        if (runQueue.isEmpty()) {
            log.info("Empty run queue for session {}, scope={}", sessionId, intent.getScope());
            state = State.IDLE;
            return false;
        }
        this.runIndex = 0;
        this.reason = null;
        this.idleRetryCount = 0;
        this.lastAdvancedAssistantMessageId = null;

        subscribeIdleEvent();

        state = State.RUNNING;
        ExecutionIntent.markConsumed(sessionId);
        broadcastProgress("orchestrator.started");

        log.info("Orchestrator started for session {}, scope={}, runTotal={}, trigger={}",
                sessionId, intent.getScope(), runQueue.size(), intent.getTrigger());

        executor.submit(this::advanceToNext);
        return true;
    }

    /** 从暂停恢复；若编排器已 IDLE 但仍有未完成待办，则自动续跑（恢复孤儿状态） */
    public boolean resume() {
        if (state == State.RUNNING) {
            return true;
        }
        if (state == State.PAUSED) {
            return resumeFromPaused();
        }
        if (hasRunnableTodos()) {
            log.info("Orchestrator resume recovery for session {}, prior state={}", sessionId, state);
            ExecutionIntent.Info recovery = buildRecoveryIntent();
            return start(recovery);
        }
        log.warn("Orchestrator not resumable for session {}, state={}", sessionId, state);
        return false;
    }

    private boolean resumeFromPaused() {
        List<SessionTodo.Info> todos = SessionTodo.get(sessionId);
        if (todos == null || todos.isEmpty()) {
            state = State.COMPLETED;
            broadcastProgress("orchestrator.completed");
            return true;
        }
        this.runQueue = TodoRunQueue.rebuild(todos);
        if (runQueue.isEmpty()) {
            state = State.COMPLETED;
            broadcastProgress("orchestrator.completed");
            return true;
        }

        this.runIndex = 0;
        state = State.RUNNING;
        reason = null;
        idleRetryCount = 0;
        lastAdvancedAssistantMessageId = null;
        subscribeIdleEvent();
        broadcastProgress("orchestrator.started");

        executor.submit(this::advanceToNext);
        return true;
    }

    private boolean hasRunnableTodos() {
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

    private ExecutionIntent.Info buildRecoveryIntent() {
        ExecutionIntent.Info recovery = intent != null ? intent : new ExecutionIntent.Info();
        recovery.setSessionId(sessionId);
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

    /** 用户暂停 */
    public void pause() {
        if (state != State.RUNNING) {
            return;
        }
        state = State.PAUSED;
        reason = "user_pause";
        unsubscribeIdleEvent();
        broadcastProgress("orchestrator.paused");
        log.info("Orchestrator paused by user for session {}", sessionId);
    }

    /** 清除编排器状态 */
    public void reset() {
        unsubscribeIdleEvent();
        state = State.IDLE;
        runQueue = null;
        runIndex = -1;
        reason = null;
        intent = null;
        ExecutionIntent.clear(sessionId);
    }

    // ===== 核心编排循环 =====

    private static final int ORCHESTRATOR_POOL_SIZE = 5;

    private static final ScheduledExecutorService executor = Executors.newScheduledThreadPool(ORCHESTRATOR_POOL_SIZE, r -> {
        Thread t = new Thread(r, "todo-orchestrator");
        t.setDaemon(true);
        return t;
    });

    private void advanceToNext() {
        if (state != State.RUNNING) {
            return;
        }

        if (runIndex < 0 || runIndex >= runQueue.size()) {
            finishOrchestrator(true, "all_completed");
            return;
        }

        SessionTodo.Info todo = runQueue.get(runIndex);
        if (todo == null) {
            reason = "null_todo_at_index_" + runIndex;
            finishOrchestrator(false, reason);
            return;
        }

        String todoId = todo.getId();
        String content = todo.getContent();
        if (todoId == null || todoId.isBlank() || content == null || content.isBlank()) {
            reason = "invalid_todo_at_index_" + runIndex;
            finishOrchestrator(false, reason);
            return;
        }

        // 1. 标 in_progress（已 in_progress 则跳过，便于 pause/resume 续跑）
        String currentStatus = todo.getStatus() != null ? todo.getStatus().toLowerCase() : "pending";
        if (!"in_progress".equals(currentStatus)) {
            SessionTodo.UpdateResult inProgressResult = SessionTodo.updateStatusById(sessionId, todoId, "in_progress");
            if (!inProgressResult.isOk()) {
                reason = "mark_in_progress_failed: " + inProgressResult.getError();
                finishOrchestrator(false, reason);
                return;
            }
        }

        broadcastProgress("orchestrator.progress");

        // 2. 构造执行 prompt（含 TodoTurnGuard enrich）
        String enrichedContent = TodoTurnGuard.enrichExecutionPrompt(sessionId, content);
        String executionPrompt = buildExecutionPrompt(todo, runIndex + 1, runQueue.size(), content, enrichedContent);

        // 3. 提交执行
        String agent = intent != null && intent.getAgent() != null ? intent.getAgent() : "";
        try {
            ChatService.INSTANCE.promptSyntheticUser(sessionId, executionPrompt, agent, null, null);
        } catch (Exception e) {
            reason = "execute_failed: " + e.getMessage();
            finishOrchestrator(false, reason);
        }
    }

    private volatile int idleRetryCount = 0;
    private static final int MAX_IDLE_FINISH_RETRIES = 40;
    private static final long IDLE_FINISH_RETRY_MS = 250;

    /** idle / prompt.complete 回调：LLM 完成当前待办 */
    private void onSessionIdle() {
        synchronized (advanceLock) {
            if (state != State.RUNNING) {
                return;
            }

            TerminalTurn turn = assessTerminalTurn();
            if (!turn.terminal()) {
                if (isSessionBusy()) {
                    executor.schedule(this::onSessionIdle, IDLE_FINISH_RETRY_MS, TimeUnit.MILLISECONDS);
                    return;
                }
                if (idleRetryCount < MAX_IDLE_FINISH_RETRIES) {
                    idleRetryCount++;
                    executor.schedule(this::onSessionIdle, IDLE_FINISH_RETRY_MS, TimeUnit.MILLISECONDS);
                } else {
                    reason = "idle_timeout: assistant turn not terminal";
                    state = State.PAUSED;
                    unsubscribeIdleEvent();
                    broadcastProgress("orchestrator.paused");
                    log.warn("Orchestrator idle without terminal assistant for session {} after {} retries",
                            sessionId, MAX_IDLE_FINISH_RETRIES);
                }
                return;
            }
            idleRetryCount = 0;

            if (turn.messageId() != null && turn.messageId().equals(lastAdvancedAssistantMessageId)) {
                log.debug("Orchestrator skip duplicate idle for session {}, messageId={}",
                        sessionId, turn.messageId());
                return;
            }

            if (!isOrchestratorExecutionTurn(turn)) {
                if (isSessionBusy()) {
                    executor.schedule(this::onSessionIdle, IDLE_FINISH_RETRY_MS, TimeUnit.MILLISECONDS);
                    return;
                }
                log.debug("Orchestrator skip non-execution idle for session {}, messageId={}",
                        sessionId, turn.messageId());
                return;
            }

            String finish = turn.finish();
            if (!TodoTurnGuard.isSuccessfulExecutionFinish(finish, false)) {
                reason = "todo_aborted: " + (runIndex >= 0 && runIndex < runQueue.size()
                        ? runQueue.get(runIndex).getContent() : "");
                state = State.PAUSED;
                unsubscribeIdleEvent();
                broadcastProgress("orchestrator.paused");
                return;
            }

            // 检查 needsUserClarification
            String lastText = turn.text();
            if (TodoRunQueue.needsUserClarification(lastText)) {
                reason = "clarification_needed: " + truncate(lastText, 80);
                state = State.PAUSED;
                unsubscribeIdleEvent();
                broadcastProgress("orchestrator.paused");
                return;
            }

            // 正常终态 → 标 completed
            if (runIndex >= 0 && runIndex < runQueue.size()) {
                SessionTodo.Info current = runQueue.get(runIndex);
                if (current != null && current.getId() != null) {
                    SessionTodo.UpdateResult completed = SessionTodo.updateStatusById(
                            sessionId, current.getId(), "completed");
                    if (!completed.isOk()) {
                        reason = "mark_completed_failed: " + completed.getError();
                        state = State.PAUSED;
                        unsubscribeIdleEvent();
                        broadcastProgress("orchestrator.paused");
                        log.warn("Orchestrator failed to mark todo completed for session {}: {}",
                                sessionId, completed.getError());
                        return;
                    }
                }
            }

            lastAdvancedAssistantMessageId = turn.messageId();
            runIndex++;
            if (runIndex >= runQueue.size()) {
                finishOrchestrator(true, "all_completed");
                return;
            }

            executor.submit(this::advanceToNext);
        }
    }

    private void finishOrchestrator(boolean success, String finishReason) {
        if (success && !allRunnableTodosCompleted()) {
            success = false;
            finishReason = "incomplete_todos";
        }
        unsubscribeIdleEvent();
        this.reason = finishReason;
        state = success ? State.COMPLETED : State.FAILED;
        ExecutionIntent.clear(sessionId);
        broadcastProgress(success ? "orchestrator.completed" : "orchestrator.failed");
        log.info("Orchestrator finished for session {}, success={}, reason={}", sessionId, success, finishReason);
    }

    // ===== SSE =====

    private void broadcastProgress(String eventType) {
        Progress p = getProgress();
        Map<String, Object> properties = p.toMap();
        // SSE 需要 {type, properties} 格式供前端 SseEventHandler 解析
        Map<String, Object> sseData = new LinkedHashMap<>();
        sseData.put("type", eventType);
        sseData.put("properties", properties);
        GlobalBus.INSTANCE.broadcast(eventType, sseData);
    }

    // ===== Bus idle 订阅 =====

    private void subscribeIdleEvent() {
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
            if ("idle".equals(type) && sessionId.equals(eventSid)) {
                executor.submit(this::onSessionIdle);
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
            if (sidObj instanceof String sid && sessionId.equals(sid)) {
                executor.submit(this::onSessionIdle);
            }
        };
        GlobalBus.on("prompt.complete", promptCompleteListener);
    }

    private void unsubscribeIdleEvent() {
        if (idleListener != null) {
            GlobalBus.off("session.status", idleListener);
            idleListener = null;
        }
        if (promptCompleteListener != null) {
            GlobalBus.off("prompt.complete", promptCompleteListener);
            promptCompleteListener = null;
        }
    }

    // ===== 辅助 =====

    private String buildExecutionPrompt(SessionTodo.Info todo, int step, int total,
                                        String content, String enrichedContent) {
        if (AgentRTProp.INSTANCE.isZh()) {
            return "你现在只执行第 " + step + "/" + total + " 条待办。\n" +
                    "当前待办：" + content + "\n\n" +
                    "严格约束：\n" +
                    "1) 只能执行当前待办，不得开始或承诺下一条待办。\n" +
                    "2) 完成本待办后给出简要结果总结，然后结束本轮（不要再调用工具）。\n\n" +
                    enrichedContent;
        }
        return "You are now executing todo step " + step + "/" + total + ".\n" +
                "Current todo: " + content + "\n\n" +
                "Strict constraints:\n" +
                "1) Only execute the current todo. Do not start or promise to start the next one.\n" +
                "2) After completing this todo, give a brief summary and end this turn (no more tool calls).\n\n" +
                enrichedContent;
    }

    private record TerminalTurn(String messageId, String finish, String text) {
        static TerminalTurn none() {
            return new TerminalTurn(null, null, "");
        }

        boolean terminal() {
            return finish != null && !finish.isBlank()
                    && LoopStateHelper.isTerminalAssistantFinish(finish);
        }
    }

    private boolean allRunnableTodosCompleted() {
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

    /** 仅当 idle 对应 synthetic 编排执行轮（非 todo_add/plan 轮）时才推进 */
    private boolean isOrchestratorExecutionTurn(TerminalTurn turn) {
        if (turn.messageId() == null || turn.messageId().isBlank()) {
            return false;
        }
        try {
            List<ChatMessage> messages = com.winning.ihs.agentrt.base.service.MessageService.INSTANCE
                    .getOrCreateSessionMessages(sessionId);
            if (messages == null || messages.isEmpty()) {
                return false;
            }
            for (int i = messages.size() - 1; i >= 0; i--) {
                ChatMessage msg = messages.get(i);
                if (msg == null || msg.getInfo() == null) continue;
                if (!turn.messageId().equals(msg.getInfo().getId())) continue;
                if (msg.getInfo().getMessageType() != ChatMsgType.ASSISTANT) {
                    return false;
                }
                for (int j = i - 1; j >= 0; j--) {
                    ChatMessage prev = messages.get(j);
                    if (prev == null || prev.getInfo() == null) continue;
                    if (prev.getInfo().getMessageType() == ChatMsgType.USER) {
                        return isSyntheticExecutionUserMessage(prev);
                    }
                    if (prev.getInfo().getMessageType() == ChatMsgType.ASSISTANT) {
                        return false;
                    }
                }
                return false;
            }
        } catch (Exception e) {
            log.debug("isOrchestratorExecutionTurn failed for {}: {}", sessionId, e.getMessage());
        }
        return false;
    }

    private static boolean isSyntheticExecutionUserMessage(ChatMessage userMessage) {
        if (userMessage == null || userMessage.getParts() == null) {
            return false;
        }
        boolean synthetic = false;
        StringBuilder text = new StringBuilder();
        for (MessagePart part : userMessage.getParts()) {
            if (part == null) continue;
            if (Boolean.TRUE.equals(part.getSynthetic())) {
                synthetic = true;
            }
            if (part.getText() != null && !part.getText().isBlank()) {
                if (!text.isEmpty()) text.append('\n');
                text.append(part.getText().strip());
            }
        }
        return synthetic && TodoTurnGuard.isTodoExecutionPrompt(text.toString());
    }

    /** 与 MainLoop / 前端 end-turn 判定对齐，使用可变缓存列表避免读到过期 finish */
    private TerminalTurn assessTerminalTurn() {
        try {
            List<ChatMessage> messages = com.winning.ihs.agentrt.base.service.MessageService.INSTANCE
                    .getOrCreateSessionMessages(sessionId);
            if (messages == null || messages.isEmpty() || !LoopStateHelper.shouldStopForTerminalAssistant(messages)) {
                return TerminalTurn.none();
            }
            for (int i = messages.size() - 1; i >= 0; i--) {
                ChatMessage msg = messages.get(i);
                if (msg == null || msg.getInfo() == null) {
                    continue;
                }
                if (msg.getInfo().getMessageType() == ChatMsgType.ASSISTANT) {
                    return new TerminalTurn(
                            msg.getInfo().getId(),
                            msg.getInfo().getFinish(),
                            TodoTurnGuard.extractAssistantText(msg));
                }
            }
        } catch (Exception e) {
            log.debug("assessTerminalTurn failed for {}: {}", sessionId, e.getMessage());
        }
        return TerminalTurn.none();
    }

    private String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }

    /** 会话仍 busy 时 LLM/工具轮次尚未结束，不应计入 idle 超时。 */
    private boolean isSessionBusy() {
        SessionStateTracker tracker = SessionStateTracker.INSTANCE;
        return tracker != null && tracker.isBusy(sessionId);
    }
}
