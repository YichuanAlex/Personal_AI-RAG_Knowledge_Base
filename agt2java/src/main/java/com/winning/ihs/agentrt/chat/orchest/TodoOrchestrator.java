package com.winning.ihs.agentrt.chat.orchest;

import com.winning.ihs.agentrt.chat.group.GroupTodoGate;
import com.winning.ihs.agentrt.core.gurad.TodoTurnGuard;
import com.winning.ihs.agentrt.sess.content.ExecutionIntent;
import com.winning.ihs.agentrt.sess.content.SessionTodo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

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
public final class TodoOrchestrator implements TodoOrchHost {

    private static final Logger log = LoggerFactory.getLogger(TodoOrchestrator.class);

    private final TodoOrchContext ctx;
    private final TodoOrchWatchdog watchdog;
    private final TodoOrchIdleHandler idleHandler;

    TodoOrchestrator(String sessionId) {
        this.ctx = new TodoOrchContext(sessionId);
        this.watchdog = new TodoOrchWatchdog(ctx, this);
        this.idleHandler = new TodoOrchIdleHandler(ctx, this, watchdog);
    }

    /** 获取会话级编排器实例 */
    public static TodoOrchestrator forSession(String sessionId) {
        return TodoOrchRegistry.forSession(sessionId);
    }

    public TodoOrchState getState() {
        return ctx.state;
    }

    /** 获取当前进度 */
    public TodoOrchProgress getProgress() {
        return buildProgress();
    }

    /** 启动编排器 */
    public boolean start(ExecutionIntent.Info intent) {
        if (ctx.state == TodoOrchState.RUNNING) {
            log.warn("Orchestrator already running for session {}", ctx.sessionId);
            return false;
        }

        List<SessionTodo.Info> todos = SessionTodo.get(ctx.sessionId);
        if (todos == null || todos.isEmpty()) {
            log.info("No todos to orchestrate for session {}", ctx.sessionId);
            return false;
        }

        ctx.intent = intent;
        ExecutionIntent.put(intent);

        ctx.runQueue = TodoRunQueue.build(todos, intent);
        if (ctx.runQueue.isEmpty()) {
            log.info("Empty run queue for session {}, scope={}", ctx.sessionId, intent.getScope());
            ctx.state = TodoOrchState.IDLE;
            return false;
        }
        ctx.runIndex = 0;
        ctx.reason = null;
        ctx.idleRetryCount = 0;
        ctx.lastAdvancedAssistantMessageId = null;

        idleHandler.subscribe();

        ctx.state = TodoOrchState.RUNNING;
        ExecutionIntent.markConsumed(ctx.sessionId);
        watchdog.start();
        broadcastProgress("orchestrator.started");

        log.info("Orchestrator started for session {}, scope={}, runTotal={}, trigger={}",
                ctx.sessionId, intent.getScope(), ctx.runQueue.size(), intent.getTrigger());

        TodoOrchPools.scheduler.submit(this::advanceToNext);
        return true;
    }

    /** 从暂停恢复；若编排器已 IDLE 但仍有未完成待办，则自动续跑（恢复孤儿状态） */
    public boolean resume() {
        if (ctx.state == TodoOrchState.RUNNING) {
            return true;
        }
        if (ctx.state == TodoOrchState.PAUSED) {
            return resumeFromPaused();
        }
        if (TodoOrchSupport.hasRunnableTodos(ctx.sessionId)) {
            log.info("Orchestrator resume recovery for session {}, prior state={}", ctx.sessionId, ctx.state);
            ExecutionIntent.Info recovery = TodoOrchSupport.buildRecoveryIntent(ctx);
            return start(recovery);
        }
        log.warn("Orchestrator not resumable for session {}, state={}", ctx.sessionId, ctx.state);
        return false;
    }

    private boolean resumeFromPaused() {
        List<SessionTodo.Info> todos = SessionTodo.get(ctx.sessionId);
        if (todos == null || todos.isEmpty()) {
            ctx.state = TodoOrchState.COMPLETED;
            broadcastProgress("orchestrator.completed");
            return true;
        }
        ctx.runQueue = TodoRunQueue.rebuild(todos);
        if (ctx.runQueue.isEmpty()) {
            ctx.state = TodoOrchState.COMPLETED;
            broadcastProgress("orchestrator.completed");
            return true;
        }

        ctx.runIndex = 0;
        ctx.state = TodoOrchState.RUNNING;
        ctx.reason = null;
        ctx.idleRetryCount = 0;
        ctx.lastAdvancedAssistantMessageId = null;
        idleHandler.subscribe();
        watchdog.start();
        broadcastProgress("orchestrator.started");

        TodoOrchPools.scheduler.submit(this::advanceToNext);
        return true;
    }

    /** 用户暂停 */
    public void pause() {
        if (ctx.state != TodoOrchState.RUNNING) {
            return;
        }
        pauseOrchestrator("user_pause");
        log.info("Orchestrator paused by user for session {}", ctx.sessionId);
    }

    /** 清除编排器状态 */
    public void reset() {
        unsubscribeIdleAndStopWatchdog();
        ctx.state = TodoOrchState.IDLE;
        ctx.runQueue = null;
        ctx.runIndex = -1;
        ctx.reason = null;
        ctx.intent = null;
        ExecutionIntent.clear(ctx.sessionId);
    }

    @Override
    public void advanceToNext() {
        try {
            advanceToNextInternal();
        } catch (Throwable t) {
            log.error("Orchestrator advanceToNext failed for session {} at runIndex {}: {}",
                    ctx.sessionId, ctx.runIndex, t.getMessage(), t);
            ctx.reason = "advance_failed: " + t.getMessage();
            finishOrchestrator(false, ctx.reason);
        }
    }

    private void advanceToNextInternal() {
        if (ctx.state != TodoOrchState.RUNNING) {
            return;
        }

        if (ctx.runIndex < 0 || ctx.runIndex >= ctx.runQueue.size()) {
            finishOrchestrator(true, "all_completed");
            return;
        }

        SessionTodo.Info todo = ctx.runQueue.get(ctx.runIndex);
        if (todo == null) {
            ctx.reason = "null_todo_at_index_" + ctx.runIndex;
            finishOrchestrator(false, ctx.reason);
            return;
        }

        String todoId = todo.getId();
        String content = todo.getContent();
        if (todoId == null || todoId.isBlank() || content == null || content.isBlank()) {
            ctx.reason = "invalid_todo_at_index_" + ctx.runIndex;
            finishOrchestrator(false, ctx.reason);
            return;
        }

        String currentStatus = todo.getStatus() != null ? todo.getStatus().toLowerCase() : "pending";
        if (!"in_progress".equals(currentStatus)) {
            SessionTodo.UpdateResult inProgressResult = SessionTodo.updateStatusById(ctx.sessionId, todoId, "in_progress");
            if (!inProgressResult.isOk()) {
                ctx.reason = "mark_in_progress_failed: " + inProgressResult.getError();
                finishOrchestrator(false, ctx.reason);
                return;
            }
        }

        ctx.lastProgressAt = System.currentTimeMillis();
        broadcastProgress("orchestrator.progress");

        String enrichedContent = TodoTurnGuard.enrichExecutionPrompt(ctx.sessionId, content);
        String executionPrompt = TodoOrchExecution.buildExecutionPrompt(
                todo, ctx.runIndex + 1, ctx.runQueue.size(), content, enrichedContent);

        final String agent = ctx.intent != null && ctx.intent.getAgent() != null ? ctx.intent.getAgent() : "";
        TodoOrchExecution.submit(ctx, this, executionPrompt, agent);
    }

    @Override
    public void finishOrchestrator(boolean success, String finishReason) {
        if (success && !TodoOrchSupport.allRunnableTodosCompleted(ctx.sessionId)) {
            success = false;
            finishReason = "incomplete_todos";
        }
        unsubscribeIdleAndStopWatchdog();
        ctx.reason = finishReason;
        ctx.state = success ? TodoOrchState.COMPLETED : TodoOrchState.FAILED;
        ExecutionIntent.clear(ctx.sessionId);
        TodoOrchRegistry.remove(ctx.sessionId);
        broadcastProgress(success ? "orchestrator.completed" : "orchestrator.failed");
        log.info("Orchestrator finished for session {}, success={}, reason={}", ctx.sessionId, success, finishReason);
        GroupTodoGate.resumeAfterTodoOrchestrator(ctx.sessionId);
    }

    @Override
    public void pauseOrchestrator(String reason) {
        ctx.state = TodoOrchState.PAUSED;
        ctx.reason = reason;
        unsubscribeIdleAndStopWatchdog();
        broadcastProgress("orchestrator.paused");
    }

    @Override
    public void unsubscribeIdleAndStopWatchdog() {
        idleHandler.unsubscribe();
        watchdog.stop();
    }

    @Override
    public void broadcastProgress(String eventType) {
        TodoOrchBroadcaster.broadcast(eventType, buildProgress());
    }

    @Override
    public TodoOrchProgress buildProgress() {
        return TodoOrchProgressBuilder.build(ctx);
    }
}
