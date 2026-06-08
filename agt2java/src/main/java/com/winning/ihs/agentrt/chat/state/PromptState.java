package com.winning.ihs.agentrt.chat.state;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;;
import com.winning.ihs.agentrt.msg.core.ChatMessage;

/**
    * Prompt state mutex and callback queue
    * Methods: start(sessionID), cancel(sessionID), assertNotBusy(sessionID)
    * Fields: memoryFlushedSessions (Set), OUTPUT_TOKEN_MAX (int)
    * Instance.state for worktree-scoped state + AbortController
    * Java uses ConcurrentHashMap + AtomicBoolean for mutex + callback queue
 */
public class PromptState {

    /** 最大输出 token 数 */
    private static final int OUTPUT_TOKEN_MAX = 32_000;

    /** 已执行内存刷写的会话集合 */
    public static final java.util.Set<String> memoryFlushedSessions = java.util.concurrent.ConcurrentHashMap.newKeySet();

    // ===== 会话级状态（

    /** 会话状态注册表 — 存储每个会话的互斥锁和回调 */
    private static final java.util.concurrent.ConcurrentHashMap<String, PromptStateItem> state =
            new java.util.concurrent.ConcurrentHashMap<>();

    // ===== start (

    /**
        * Acquire the prompt mutex for a session
        * Returns true if we got the lock (new session loop starts)
        * Returns false if the session is already busy (caller should queue callback)
     */
    public static boolean start(String sessionID) {
        PromptStateItem existing = state.putIfAbsent(sessionID,
                new PromptStateItem(new AtomicBoolean(true), new ArrayList<>()));
        return existing == null; // null means we successfully created (got the lock)
    }

    // ===== cancel (

    /**
        * Release the prompt mutex for a session, reject all queued callbacks
     */
    public static void cancel(String sessionID) {
        PromptStateItem item = state.remove(sessionID);
        if (item != null) {
            item.busy.set(false);
        }
    }

    // ===== assertNotBusy (

    /**
        * Throw if session is already busy
     */
    public static void assertNotBusy(String sessionID) {
        if (state.containsKey(sessionID)) {
            throw new IllegalStateException("Session " + sessionID + " is already busy");
        }
    }

    // ===== Queue callback (

    // addCallback 和 resolveCallbacks 已删除 — MainLoop 合并后不再需要回调队列

    public static int getOutputTokenMax() {
        return OUTPUT_TOKEN_MAX;
    }
}

