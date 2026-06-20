package com.winning.ihs.agentrt.chat.group;

import java.util.concurrent.ConcurrentHashMap;

/**
 * 群组发言上下文 — 把主会话当前成员 turn 映射回群组与席位。
 *
 * <p>主持器异步叫席时登记；成员 end_turn 后 unregister。
 */
public final class GroupSpeechContext {

    public record Speech(String groupId, String groupSessionId, String memberId,
                         String phase, int round) {}

    private static final ConcurrentHashMap<String, Speech> BY_SESSION = new ConcurrentHashMap<>();

    private GroupSpeechContext() {}

    public static void register(String sessionId, Speech speech) {
        if (sessionId == null || speech == null) return;
        BY_SESSION.put(sessionId, speech);
    }

    public static Speech get(String sessionId) {
        return sessionId == null ? null : BY_SESSION.get(sessionId);
    }

    public static void unregister(String sessionId) {
        if (sessionId != null) {
            BY_SESSION.remove(sessionId);
        }
    }
}
