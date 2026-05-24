package com.winning.ihs.agentrt.chat.state;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;;
import com.winning.ihs.agentrt.msg.core.ChatMessage;


/**
 * Prompt state mutex and callback queue — mirrors TS PromptState.ts 1:1.
 *
 * Methods: start(sessionID), cancel(sessionID), assertNotBusy(sessionID)
 * Fields: memoryFlushedSessions (Set), OUTPUT_TOKEN_MAX (int)
 *
 * TS uses Instance.state for worktree-scoped state + AbortController.
 * Java uses ConcurrentHashMap + AtomicBoolean for mutex + callback queue.
 */
public class PromptState {

    /** 最大输出 token 数 */
    private static final int OUTPUT_TOKEN_MAX = 32_000;

    /** 已执行内存刷写的会话集合 — 对应 TS PromptState.memoryFlushedSessions */
    public static final java.util.Set<String> memoryFlushedSessions = java.util.concurrent.ConcurrentHashMap.newKeySet();

    // ===== 会话级状态（对应 TS PromptState.state Record<string, PromptStateItem>） =====

    /** 会话状态注册表 — 存储每个会话的互斥锁和回调 */
    private static final java.util.concurrent.ConcurrentHashMap<String, PromptStateItem> state =
            new java.util.concurrent.ConcurrentHashMap<>();

    // ===== start (mirrors TS PromptState.start) =====

    /**
     * Acquire the prompt mutex for a session.
     * Mirrors TS PromptState.start(sessionID).
     *
     * Returns true if we got the lock (new session loop starts).
     * Returns false if the session is already busy (caller should queue callback).
     */
    public static boolean start(String sessionID) {
        PromptStateItem existing = state.putIfAbsent(sessionID,
                new PromptStateItem(new AtomicBoolean(true), new ArrayList<>()));
        return existing == null; // null means we successfully created (got the lock)
    }

    // ===== cancel (mirrors TS PromptState.cancel) =====

    /**
     * Release the prompt mutex for a session, reject all queued callbacks.
     * Mirrors TS PromptState.cancel(sessionID).
     */
    public static void cancel(String sessionID) {
        PromptStateItem item = state.remove(sessionID);
        if (item != null) {
            item.busy.set(false);
        }
    }

    // ===== assertNotBusy (mirrors TS PromptState.assertNotBusy) =====

    /**
     * Throw if session is already busy. Mirrors TS PromptState.assertNotBusy(sessionID).
     */
    public static void assertNotBusy(String sessionID) {
        if (state.containsKey(sessionID)) {
            throw new IllegalStateException("Session " + sessionID + " is already busy");
        }
    }

    // ===== Queue callback (mirrors TS pushing resolve/reject onto callbacks) =====

    /**
     * Add a callback to be resolved when the current loop finishes.
     * Mirrors TS pushing { resolve, reject } onto PromptStateItem.callbacks.
     */
    public static void addCallback(String sessionID, Consumer<ChatMessage> callback) {
        PromptStateItem item = state.get(sessionID);
        if (item != null) {
            item.callbacks.add(callback);
        }
    }

    // ===== Resolve callbacks (mirrors TS MainLoop resolving queued promises) =====

    /**
     * Resolve all queued callbacks with the final result.
     * Mirrors TS MainLoop iterating s[sessionID].callbacks and calling q.resolve(item).
     */
    public static void resolveCallbacks(String sessionID, ChatMessage result) {
        PromptStateItem item = state.get(sessionID);
        if (item != null) {
            for (Consumer<ChatMessage> callback : item.callbacks) {
                callback.accept(result);
            }
            item.callbacks.clear();
        }
    }

    public static int getOutputTokenMax() {
        return OUTPUT_TOKEN_MAX;
    }
}

