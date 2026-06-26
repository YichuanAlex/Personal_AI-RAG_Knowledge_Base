package com.winning.ihs.agentrt.chat.handler;

import java.util.concurrent.ConcurrentHashMap;

/** 会话内 write_begin → write_content 两阶段写入的目标路径。 */
public final class WriteSessionState {

    private static final ConcurrentHashMap<String, Entry> BY_SESSION = new ConcurrentHashMap<>();

    private WriteSessionState() {}

    record Entry(String path, String absolutePath) {}

    public static void set(String sessionId, String path, String absolutePath) {
        if (sessionId == null || sessionId.isBlank() || path == null || path.isBlank()) {
            return;
        }
        BY_SESSION.put(sessionId, new Entry(path, absolutePath != null ? absolutePath : path));
    }

    public static String pathFor(String sessionId) {
        Entry entry = sessionId != null ? BY_SESSION.get(sessionId) : null;
        return entry != null ? entry.path() : "";
    }

    static String absolutePathFor(String sessionId) {
        Entry entry = sessionId != null ? BY_SESSION.get(sessionId) : null;
        return entry != null ? entry.absolutePath() : "";
    }

    public static void clear(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        BY_SESSION.remove(sessionId);
    }
}
