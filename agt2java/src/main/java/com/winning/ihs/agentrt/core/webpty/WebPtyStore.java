package com.winning.ihs.agentrt.core.webpty;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
    * PTY 会话存储
    * 持久化 PTY 会话状态
 */
public class WebPtyStore {

    private final Map<String, WebPtySession> sessions = new ConcurrentHashMap<>(); // 按会话 ID 索引的 PTY 会话映射

    /**
        * 获取会话
     */
    public WebPtySession get(String sessionID) {
        return sessions.get(sessionID);
    }

    /**
        * 保存会话
     */
    public void save(WebPtySession session) {
        sessions.put(session.getSessionID(), session);
    }

    /**
        * 移除会话
     */
    public void remove(String sessionID) {
        sessions.remove(sessionID);
    }

    /**
        * 列出所有会话
     */
    public List<WebPtySession> list() {
        return List.copyOf(sessions.values());
    }

    public Map<String, WebPtySession> getSessions() { return sessions; }
}