package com.winning.ihs.agentrt.chat.handler;

import java.util.Map;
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

    public static boolean isWritePhaseTool(String toolName) {
        return "write_begin".equals(toolName) || "write_content".equals(toolName);
    }

    /**
     * 权限评估用的目标路径：input 中的 path/filePath 优先；write_begin/write_content 回退会话登记路径。
     */
    public static String resolveActionPath(String toolName, String sessionId, Map<String, Object> input) {
        String fromInput = pathFromMap(input);
        if (!fromInput.isBlank()) {
            return fromInput;
        }
        if (isWritePhaseTool(toolName) && sessionId != null && !sessionId.isBlank()) {
            return pathFor(sessionId);
        }
        return "";
    }

    private static String pathFromMap(Map<String, Object> input) {
        if (input == null || input.isEmpty()) {
            return "";
        }
        Object path = input.get("path");
        if (path instanceof String s && !s.isBlank()) {
            return s.trim();
        }
        Object filePath = input.get("filePath");
        if (filePath instanceof String s && !s.isBlank()) {
            return s.trim();
        }
        return "";
    }
}
