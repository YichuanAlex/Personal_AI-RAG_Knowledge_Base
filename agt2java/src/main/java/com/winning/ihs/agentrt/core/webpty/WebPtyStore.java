package com.winning.ihs.agentrt.core.webpty;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * PTY 会话存储 — 对应 TS webpty/WebPtyStore.ts 1:1。
 *
 * TS WebPtyStore 持久化 PTY 会话状态。
 *
 * Java 版：结构 1:1 对齐（运行时使用 ConcurrentHashMap）。
 */
public class WebPtyStore {

    private final Map<String, WebPtySession> sessions = new ConcurrentHashMap<>(); // 按会话 ID 索引的 PTY 会话映射

    /**
     * 获取会话 — 对应 TS WebPtyStore.get()。
     */
    public WebPtySession get(String sessionID) {
        return sessions.get(sessionID);
    }

    /**
     * 保存会话 — 对应 TS WebPtyStore.save()。
     */
    public void save(WebPtySession session) {
        sessions.put(session.getSessionID(), session);
    }

    /**
     * 移除会话 — 对应 TS WebPtyStore.remove()。
     */
    public void remove(String sessionID) {
        sessions.remove(sessionID);
    }

    /**
     * 列出所有会话 — 对应 TS WebPtyStore.list()。
     */
    public List<WebPtySession> list() {
        return List.copyOf(sessions.values());
    }

    public Map<String, WebPtySession> getSessions() { return sessions; }
}