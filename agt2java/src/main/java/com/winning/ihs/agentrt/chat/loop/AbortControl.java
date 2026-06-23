package com.winning.ihs.agentrt.chat.loop;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.winning.ihs.agentrt.sess.state.SessionStateTracker;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 中止控制 — 管理会话中止标记与级联中止。
 * 从 MainLoopRunner 提取，提供静态 API 供流式处理与工具执行阶段快速感知中止状态。
 */
public final class AbortControl {
    private static final Logger log = LoggerFactory.getLogger(AbortControl.class);
    private static final ConcurrentHashMap<String, AtomicBoolean> abortRequested = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, AbortReason> abortReasons = new ConcurrentHashMap<>();

    private AbortControl() {}

    /** 请求中止会话推理 — 幂等设置中止标记、唤醒排队线程，并级联中止所有子会话 */
    public static void requestAbort(String sessionId,
                                     Map<String, PromptStateEntry> promptStates) {
        requestAbort(sessionId, promptStates, AbortReason.USER_ABORT);
    }

    public static void requestAbort(String sessionId,
                                     Map<String, PromptStateEntry> promptStates,
                                     AbortReason reason) {
        abortRequested.computeIfAbsent(sessionId, k -> new AtomicBoolean()).set(true);
        if (reason != null) {
            abortReasons.put(sessionId, reason);
        }
        PromptStateEntry stateEntry = promptStates.get(sessionId);
        boolean loopBusy = stateEntry != null && stateEntry.busy.get();
        if (stateEntry != null) {
            synchronized (stateEntry) { stateEntry.notifyAll(); }
        }
        String reasonCode = reasonCode(sessionId);
        if (!loopBusy) {
            log.info("Abort requested for session {} reason={} (no active mainLoop mutex holder)",
                    sessionId, reasonCode);
        } else {
            log.info("Abort requested for session {} reason={} while mainLoop is active; "
                    + "will take effect after current step/tool returns (HTTP tools honor read timeout)",
                    sessionId, reasonCode);
        }
        // P0-3: 级联中止所有后代会话
        Set<String> descendants = SessionHierarchy.INSTANCE.getAllDescendants(sessionId);
        if (!descendants.isEmpty()) {
            log.info("Cascade abort to {} descendant sessions of {} reason={}",
                    descendants.size(), sessionId, reasonCode);
            for (String childId : descendants) {
                abortRequested.computeIfAbsent(childId, k -> new AtomicBoolean()).set(true);
                abortReasons.put(childId, reason);
                PromptStateEntry childState = promptStates.get(childId);
                if (childState != null) {
                    synchronized (childState) { childState.notifyAll(); }
                }
            }
        }
        // 主循环未持锁但 tracker 仍 busy（例如 SSE 丢失后的僵死态）时补发 idle
        if (!loopBusy
                && SessionStateTracker.INSTANCE != null
                && SessionStateTracker.INSTANCE.isBusy(sessionId)) {
            SessionStateTracker.INSTANCE.finish(sessionId);
        }
    }

    /** 新一轮 prompt 持锁后清除中止标记，避免影响后续正常推理 */
    public static void clearAbortRequest(String sessionId) {
        abortRequested.remove(sessionId);
        abortReasons.remove(sessionId);
    }

    /** 查询会话是否已请求中止。提供给流式处理与工具执行阶段快速感知中止状态。 */
    public static boolean isAbortRequested(String sessionId) {
        AtomicBoolean flag = abortRequested.get(sessionId);
        return flag != null && flag.get();
    }

    public static AbortReason getAbortReason(String sessionId) {
        return abortReasons.get(sessionId);
    }

    public static String reasonCode(String sessionId) {
        AbortReason reason = abortReasons.get(sessionId);
        return reason != null ? reason.code() : "unknown";
    }

    /** 推理路径检测到 abort 时写结构化日志，便于线上按 sessionId + reason 归因。 */
    public static void logAbort(String sessionId, String phase) {
        if (!isAbortRequested(sessionId)) {
            return;
        }
        log.info("Inference aborted: session={} phase={} abort_reason={}",
                sessionId, phase, reasonCode(sessionId));
    }
}
