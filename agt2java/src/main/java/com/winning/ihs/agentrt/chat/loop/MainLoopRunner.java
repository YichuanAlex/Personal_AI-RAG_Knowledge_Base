package com.winning.ihs.agentrt.chat.loop;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.base.utils.Bus;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.sess.state.SessionStateTracker;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 主循环运行器 — 编排会话的互斥锁获取、推理循环、后处理。
 *
 * 中止控制委托 {@link AbortControl}，迭代执行委托 {@link LoopIterExecutor}，
 * 分支路由委托 {@link MainTurnRouter}，状态检查委托 {@link LoopStateHelper}。
 */
public class MainLoopRunner {
    private static final Logger log = LoggerFactory.getLogger(MainLoopRunner.class);
    private final Map<String, PromptStateEntry> promptStates = new ConcurrentHashMap<>();

    /** 请求中止会话推理 — 委托 AbortControl */
    public void requestAbort(String sessionId) {
        requestAbort(sessionId, AbortReason.USER_ABORT);
    }

    public void requestAbort(String sessionId, AbortReason reason) {
        AbortControl.requestAbort(sessionId, promptStates, reason);
    }

    /** 保持外部 API 兼容：SessionProcessor / ToolCallExecutor / StreamDispatch 等调用 */
    public static boolean isAbortRequested(String sessionId) {
        return AbortControl.isAbortRequested(sessionId);
    }

    /** 保持外部 API 兼容：ChatService 调用 */
    public static void clearAbortRequest(String sessionId) {
        AbortControl.clearAbortRequest(sessionId);
    }

    /** ResumeWorker 重入入口 */
    public ChatMessage mainLoopPublic(String sessionId) {
        return mainLoop(sessionId, null, null);
    }

    public ChatMessage mainLoop(String sessionId, String extraSystemPrompt) {
        return mainLoop(sessionId, extraSystemPrompt, null);
    }

    /**
     * 主循环核心方法 — 获取互斥锁后进入推理循环。
     * 每轮解析消息状态，根据分支类型执行不同路径，
     * 直到获得完整回复或遇到中止/错误时退出。
     */
    public ChatMessage mainLoop(String sessionId, String extraSystemPrompt, ChatMessage pendingUserMsg) {
        PromptStateEntry stateEntry;
        try {
            stateEntry = acquireMutex(sessionId, pendingUserMsg);
        } catch (AbortedException e) {
            log.info("MainLoop skipped queued prompt for session {} (abort_reason={})",
                    sessionId, AbortControl.reasonCode(sessionId));
            return null;
        }
        // 持锁后再清除中止标记，避免新 prompt 在路由/抢占阶段过早 clear，抹掉仍在跑的 MainLoop 的 abort
        AbortControl.clearAbortRequest(sessionId);
        stateEntry.depth = SessionHierarchy.INSTANCE.getDepth(sessionId);
        boolean errored = false;
        try {
            if (AbortControl.isAbortRequested(sessionId)) {
                AbortControl.logAbort(sessionId, "main_loop_pre_work");
                return null;
            }
            if (pendingUserMsg != null) {
                addPendingUserMessage(sessionId, pendingUserMsg);
            }
            MainTurnRouter turnRouter = new MainTurnRouter();
            LoopIterExecutor iterExecutor = new LoopIterExecutor(turnRouter);
            int step = 0;
            while (true) {
                if (AbortControl.isAbortRequested(sessionId)) {
                    AbortControl.logAbort(sessionId, "main_loop_step");
                    break;
                }
                SessionStateTracker.INSTANCE.start(sessionId);
                step++;
                log.info("MainLoop step {} for session {}", step, sessionId);
                try {
                    if (iterExecutor.execute(sessionId, stateEntry, extraSystemPrompt, step)) {
                        break;
                    }
                } catch (Exception e) {
                    errored = true;
                    String stackTrace = e.toString();
                    if (e.getCause() != null) stackTrace += " | Cause: " + e.getCause().toString();
                    log.error("MainLoop exception for session {}: {}", sessionId, stackTrace, e);
                    GlobalBus.INSTANCE.broadcast("prompt_error", Map.of(
                            "type", "prompt_error",
                            "properties", Map.of("sessionID", sessionId, "error", e.getMessage(), "stackTrace", stackTrace)));
                    break;
                }
            }
            cleanupSession(sessionId);
            return findResultMessage(sessionId);
        } catch (Throwable e) {
            log.error("MainLoop fatal for session {}: {}", sessionId, e.getMessage(), e);
            throw new IllegalStateException(
                    "Session " + sessionId + " loop interrupted: " + e.getMessage(), e);
        } finally {
            releaseMutex(sessionId, stateEntry, errored);
        }
    }

    public Map<String, PromptStateEntry> getPromptStates() { return promptStates; }

    // ================== 互斥锁管理 ==================

    /** 获取会话互斥锁，非空闲则排队等待；排队期间若 abort 则跳过本次 prompt */
    private PromptStateEntry acquireMutex(String sessionId, ChatMessage pendingUserMsg) {
        PromptStateEntry stateEntry = promptStates.computeIfAbsent(sessionId, k ->
                new PromptStateEntry(new AtomicBoolean(false)));
        if (stateEntry.busy.compareAndSet(false, true)) {
            return stateEntry;
        }

        int queueTimeoutMs = com.winning.ihs.agentrt.core.config.AgentRTProp.INSTANCE.getStability().getQueueTimeout();
        log.info("Session {} is busy, queueing for {}ms{}", sessionId, queueTimeoutMs,
                pendingUserMsg != null ? " (with pending synthetic user message)" : "");
        stateEntry.queueWaiters.incrementAndGet();
        long deadline = System.currentTimeMillis() + queueTimeoutMs;
        try {
            while (!stateEntry.busy.compareAndSet(false, true)) {
                if (AbortControl.isAbortRequested(sessionId)) {
                    AbortControl.logAbort(sessionId, "mutex_queue");
                    throw new AbortedException(sessionId);
                }
                long remaining = deadline - System.currentTimeMillis();
                if (remaining <= 0) {
                    log.warn("Session {} still busy after queue timeout", sessionId);
                    throw new IllegalStateException("Session " + sessionId + " is busy (queue timeout)");
                }
                synchronized (stateEntry) {
                    stateEntry.wait(remaining);
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Session " + sessionId + " queue interrupted");
        } finally {
            stateEntry.queueWaiters.decrementAndGet();
        }
        if (AbortControl.isAbortRequested(sessionId)) {
            stateEntry.busy.set(false);
            synchronized (stateEntry) {
                stateEntry.notifyAll();
            }
            AbortControl.logAbort(sessionId, "mutex_acquire");
            throw new AbortedException(sessionId);
        }
        return stateEntry;
    }

    /** 释放互斥锁并触发后处理事件 */
    private void releaseMutex(String sessionId, PromptStateEntry stateEntry, boolean errored) {
        boolean handoff;
        stateEntry.busy.set(false);
        synchronized (stateEntry) {
            handoff = stateEntry.queueWaiters.get() > 0;
            stateEntry.notifyAll();
        }
        if (handoff) {
            log.debug("Session {} mutex handoff to queued worker — defer idle/session.end", sessionId);
            return;
        }
        SessionStateTracker.INSTANCE.finish(sessionId);
        // 保留 promptStates 条目：释放后若 remove，并发 synthetic-user 会 computeIfAbsent 出新条目，
        // 与仍在 wait 的旧 PromptStateEntry 并行 acquire，导致同 session 双 MainLoop（同时吐字）。
        // 发射 session.end 事件，触发 SessionLifecycleManager 统一清理所有会话级状态
        Map<String, Object> endProps = new LinkedHashMap<>();
        endProps.put("sessionID", sessionId);
        GlobalBus.emit("session.end", new Bus.GlobalBusEventPayload(null,
                new Bus.EventPayload("session.end", endProps)));
        if (!errored) {
            // broadcast 现已同时推送 SSE + 进程内静态监听器（ChatStateCallback 等），无需额外 emit
            Map<String, Object> completeProps = new LinkedHashMap<>();
            completeProps.put("sessionID", sessionId);
            GlobalBus.INSTANCE.broadcast("prompt.complete", Map.of(
                    "type", "prompt.complete", "properties", completeProps));
        }
    }

    // ================== 用户消息 / 后处理 ==================
    /** 互斥锁获取后，将 pending 用户消息加入消息存储并广播 SSE 事件 */
    private void addPendingUserMessage(String sessionId, ChatMessage pendingUserMsg) {
        log.info("Adding pending synthetic user message for session {} after mutex acquisition", sessionId);
        MessageService.INSTANCE.getOrCreateSessionMessages(sessionId);
        MessageService.INSTANCE.addMessage(sessionId, pendingUserMsg);
        Map<String, Object> msgProps = new LinkedHashMap<>();
        msgProps.put("info", pendingUserMsg.getInfo());
        GlobalBus.INSTANCE.broadcast("message.updated", Map.of(
                "type", "message.updated", "properties", msgProps));
        for (MessagePart part : pendingUserMsg.getParts()) {
            if (part != null) {
                GlobalBus.INSTANCE.broadcast("message.part.updated", Map.of(
                        "type", "message.part.updated", "properties", Map.of("part", part)));
            }
        }
    }

    /** 会话循环结束后的清理：压缩历史消息（失败不阻断返回） */
    private void cleanupSession(String sessionId) {
        try {
            CompactBridge.INSTANCE.postLoopPrune(sessionId, MessageService.INSTANCE.getMessages(sessionId));
        } catch (Exception e) {
            log.warn("Session compaction failed for session {}: {}", sessionId, e.getMessage());
        }
    }

    /** 查找最终的非用户消息作为返回结果 */
    private ChatMessage findResultMessage(String sessionId) {
        List<ChatMessage> finalMsgs = MessageService.INSTANCE.getMessages(sessionId);
        for (int i = finalMsgs.size() - 1; i >= 0; i--) {
            if (finalMsgs.get(i).getInfo().getMessageType() != ChatMsgType.USER) {
                return finalMsgs.get(i);
            }
        }
        return null;
    }

}
