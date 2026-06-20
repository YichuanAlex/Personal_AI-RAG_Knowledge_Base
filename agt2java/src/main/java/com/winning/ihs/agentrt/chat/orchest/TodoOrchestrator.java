package com.winning.ihs.agentrt.chat.orchest;

import com.winning.ihs.agentrt.base.model.Session;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.base.service.SessionService;
import com.winning.ihs.agentrt.base.utils.Bus;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.chat.service.ChatService;
import com.winning.ihs.agentrt.core.project.Instance;
import com.winning.ihs.agentrt.core.project.InstanceContext;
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

    /** 最近一次推进动作时间戳（提交执行 / 完成一条待办时刷新），供看门狗判定停摆 */
    private volatile long lastProgressAt;
    /** 看门狗任务句柄 */
    private volatile ScheduledFuture<?> watchdogFuture;
    /** 看门狗自愈重试计数 */
    private volatile int watchdogRecoveries;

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
        startWatchdog();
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
        startWatchdog();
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
        stopWatchdog();
        broadcastProgress("orchestrator.paused");
        log.info("Orchestrator paused by user for session {}", sessionId);
    }

    /** 清除编排器状态 */
    public void reset() {
        unsubscribeIdleEvent();
        stopWatchdog();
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

    /**
     * 看门狗专用单线程调度器 —— 刻意独立于业务池 executor。
     * 这样即使业务池 5 线程被挂起的 LLM 请求全部占死，看门狗仍能运行、发现停摆并自愈/告警。
     */
    private static final ScheduledExecutorService watchdogScheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "todo-orchestrator-watchdog");
        t.setDaemon(true);
        return t;
    });

    /**
     * 待办执行专用线程池 —— 跑同步阻塞的 promptSyntheticUser（整轮 LLM）。
     * 刻意与编排调度池 executor、看门狗 watchdogScheduler 隔离：
     * 一个会话的 LLM 执行（哪怕挂起）只占用本池线程，绝不阻塞其他会话的推进调度与看门狗。
     * 采用 cached 池：每个活跃编排会话同时至多一条待办在执行，按需弹性扩容、空闲回收。
     */
    private static final ExecutorService executionExecutor = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "todo-orchestrator-exec");
        t.setDaemon(true);
        return t;
    });

    /** 看门狗轮询间隔 */
    private static final long WATCHDOG_INTERVAL_MS = 30_000;
    /** 非 busy 且超过该时长无推进 → 判定推进任务丢失/被吞，触发自愈 */
    private static final long WATCHDOG_STALL_MS = 90_000;
    /** busy（LLM/工具仍在跑）但超过该时长无推进 → 疑似请求挂起，仅告警 */
    private static final long WATCHDOG_BUSY_WARN_MS = 360_000;
    /** 看门狗自愈最大重试次数，超过则暂停等待人工介入 */
    private static final int MAX_WATCHDOG_RECOVERIES = 3;

    /**
     * 推进入口：必须吞掉所有异常并转为显式终态，否则 executor.submit 的 Future 无人读取，
     * 任何 RuntimeException 都会被 ScheduledThreadPoolExecutor 静默丢弃 → 编排器永久卡在 RUNNING。
     */
    private void advanceToNext() {
        try {
            advanceToNextInternal();
        } catch (Throwable t) {
            log.error("Orchestrator advanceToNext failed for session {} at runIndex {}: {}",
                    sessionId, runIndex, t.getMessage(), t);
            reason = "advance_failed: " + t.getMessage();
            finishOrchestrator(false, reason);
        }
    }

    private void advanceToNextInternal() {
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

        // 记录推进动作，喂狗（提交执行前刷新，避免长轮次被误判停摆）
        lastProgressAt = System.currentTimeMillis();
        broadcastProgress("orchestrator.progress");

        // 2. 构造执行 prompt（含 TodoTurnGuard enrich）
        String enrichedContent = TodoTurnGuard.enrichExecutionPrompt(sessionId, content);
        String executionPrompt = buildExecutionPrompt(todo, runIndex + 1, runQueue.size(), content, enrichedContent);

        // 3. 提交执行 —— 异步派发到执行专用池，advanceToNext 立即返回，不在调度池上同步阻塞整轮 LLM。
        //    推进由 onSessionIdle（prompt.complete / idle 事件）驱动，无需在此等待返回值。
        final String agent = intent != null && intent.getAgent() != null ? intent.getAgent() : "";
        executionExecutor.submit(() -> runTodoExecutionWithContext(() -> {
            try {
                ChatService.INSTANCE.promptSyntheticUser(sessionId, executionPrompt, agent, null, null);
            } catch (Throwable e) {
                log.error("Orchestrator execution failed for session {} at runIndex {}: {}",
                        sessionId, runIndex, e.getMessage(), e);
                reason = "execute_failed: " + e.getMessage();
                finishOrchestrator(false, reason);
            }
        }));
    }

    /**
     * 编排器在独立线程池执行 prompt，须与 {@code ChatController.runWithRequestContext} 对齐：
     * McpHelpGate、SessionConnToolFilter 等依赖 {@link RequestCtx#currentSessionId()}。
     */
    private void runTodoExecutionWithContext(Runnable action) {
        String userId = null;
        String workspaceDir = Instance.directory();
        if (SessionService.INSTANCE != null) {
            Session session = SessionService.INSTANCE.getById(sessionId);
            if (session != null) {
                userId = session.getUserId();
                if (session.getDirectory() != null && !session.getDirectory().isBlank()) {
                    workspaceDir = session.getDirectory().trim();
                }
            }
        }
        final String resolvedWorkspaceDir = workspaceDir;
        RequestCtx.setCurrent(sessionId, userId, null);
        try {
            InstanceContext.run(resolvedWorkspaceDir, action);
        } finally {
            RequestCtx.clear();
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
                    stopWatchdog();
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
                log.warn("Orchestrator paused (todo_aborted) for session {} at runIndex {}, finish={}",
                        sessionId, runIndex, finish);
                state = State.PAUSED;
                unsubscribeIdleEvent();
                stopWatchdog();
                broadcastProgress("orchestrator.paused");
                return;
            }

            // 检查 needsUserClarification
            String lastText = turn.text();
            if (TodoRunQueue.needsUserClarification(lastText)) {
                reason = "clarification_needed: " + truncate(lastText, 80);
                log.info("Orchestrator paused (clarification_needed) for session {} at runIndex {}",
                        sessionId, runIndex);
                state = State.PAUSED;
                unsubscribeIdleEvent();
                stopWatchdog();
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
                        stopWatchdog();
                        broadcastProgress("orchestrator.paused");
                        log.warn("Orchestrator failed to mark todo completed for session {}: {}",
                                sessionId, completed.getError());
                        return;
                    }
                }
            }

            lastAdvancedAssistantMessageId = turn.messageId();
            runIndex++;
            // 完成一条，喂狗
            lastProgressAt = System.currentTimeMillis();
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
        stopWatchdog();
        this.reason = finishReason;
        state = success ? State.COMPLETED : State.FAILED;
        ExecutionIntent.clear(sessionId);
        INSTANCES.remove(sessionId);
        broadcastProgress(success ? "orchestrator.completed" : "orchestrator.failed");
        log.info("Orchestrator finished for session {}, success={}, reason={}", sessionId, success, finishReason);
    }

    // ===== 看门狗：发现编排器停摆（推进任务丢失 / LLM 请求挂起）并自愈或告警 =====

    private void startWatchdog() {
        stopWatchdog();
        watchdogRecoveries = 0;
        lastProgressAt = System.currentTimeMillis();
        watchdogFuture = watchdogScheduler.scheduleWithFixedDelay(() -> {
            try {
                watchdogCheck();
            } catch (Throwable t) {
                log.warn("Orchestrator watchdog error for session {}: {}", sessionId, t.getMessage());
            }
        }, WATCHDOG_INTERVAL_MS, WATCHDOG_INTERVAL_MS, TimeUnit.MILLISECONDS);
    }

    private void stopWatchdog() {
        ScheduledFuture<?> f = watchdogFuture;
        if (f != null) {
            f.cancel(false);
            watchdogFuture = null;
        }
    }

    /**
     * 周期检查：
     * - 非 RUNNING：自行停表。
     * - busy（LLM/工具仍在跑）：仅在异常超长时告警（疑似请求挂起），不强行中断（中断属 LLM 超时治理范畴）。
     * - 非 busy 且长时间无推进：判定推进任务被静默丢弃/吞没，重新提交 advanceToNext 自愈；
     *   超过最大重试次数则暂停，等待人工 resume，避免无限空转。
     */
    private void watchdogCheck() {
        if (state != State.RUNNING) {
            stopWatchdog();
            return;
        }
        long idleMs = System.currentTimeMillis() - lastProgressAt;
        if (isSessionBusy()) {
            if (idleMs > WATCHDOG_BUSY_WARN_MS) {
                log.warn("Orchestrator watchdog: session {} busy {}ms without progress at runIndex {} (suspected hung LLM/tool request)",
                        sessionId, idleMs, runIndex);
            }
            return;
        }
        if (idleMs <= WATCHDOG_STALL_MS) {
            return;
        }
        if (watchdogRecoveries < MAX_WATCHDOG_RECOVERIES) {
            watchdogRecoveries++;
            log.warn("Orchestrator watchdog: session {} stalled {}ms at runIndex {}, re-submitting advance (recovery {}/{})",
                    sessionId, idleMs, runIndex, watchdogRecoveries, MAX_WATCHDOG_RECOVERIES);
            lastProgressAt = System.currentTimeMillis();
            executor.submit(this::advanceToNext);
        } else {
            log.warn("Orchestrator watchdog: session {} stalled beyond {} recoveries at runIndex {}, pausing for manual resume",
                    sessionId, MAX_WATCHDOG_RECOVERIES, runIndex);
            reason = "watchdog_stalled";
            state = State.PAUSED;
            unsubscribeIdleEvent();
            stopWatchdog();
            broadcastProgress("orchestrator.paused");
        }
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
