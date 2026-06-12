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

    private AbortControl() {}

    /** 请求中止会话推理 — 幂等设置中止标记、唤醒排队线程，并级联中止所有子会话 */
    public static void requestAbort(String sessionId,
                                     Map<String, PromptStateEntry> promptStates) {
        abortRequested.computeIfAbsent(sessionId, k -> new AtomicBoolean()).set(true);
        PromptStateEntry stateEntry = promptStates.get(sessionId);
        boolean loopBusy = stateEntry != null && stateEntry.busy.get();
        if (stateEntry != null) {
            synchronized (stateEntry) { stateEntry.notifyAll(); }
        }
        if (!loopBusy) {
            log.info("Abort requested for session {} (no active mainLoop mutex holder)", sessionId);
        } else {
            log.info("Abort requested for session {} while mainLoop is active; "
                    + "will take effect after current step/tool returns (HTTP tools honor read timeout)",
                    sessionId);
        }
        // P0-3: 级联中止所有后代会话
        Set<String> descendants = SessionHierarchy.INSTANCE.getAllDescendants(sessionId);
        if (!descendants.isEmpty()) {
            log.info("Cascade abort to {} descendant sessions of {}", descendants.size(), sessionId);
            for (String childId : descendants) {
                abortRequested.computeIfAbsent(childId, k -> new AtomicBoolean()).set(true);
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
        log.info("Abort requested for session {}", sessionId);
    }

    /** 新一轮 prompt 开始前清除中止标记，避免影响后续正常推理 */
    public static void clearAbortRequest(String sessionId) {
        abortRequested.remove(sessionId);
    }

    /** 查询会话是否已请求中止。提供给流式处理与工具执行阶段快速感知中止状态。 */
    public static boolean isAbortRequested(String sessionId) {
        AtomicBoolean flag = abortRequested.get(sessionId);
        return flag != null && flag.get();
    }
}
