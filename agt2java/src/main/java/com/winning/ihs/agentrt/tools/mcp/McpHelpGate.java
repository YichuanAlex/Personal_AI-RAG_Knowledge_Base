package com.winning.ihs.agentrt.tools.mcp;

import com.winning.ihs.agentrt.base.server.RequestCtx;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 会话级 mcp_help 门禁 — 同一 session 内每个 tool_key 须先 mcp_help 再 mcp_call。
 */
public final class McpHelpGate {

    private static final ConcurrentHashMap<String, Set<String>> HELPED_KEYS_BY_SESSION =
            new ConcurrentHashMap<>();

    private McpHelpGate() {
    }

    public static void recordHelp(String toolKey) {
        if (toolKey == null || toolKey.isBlank()) {
            return;
        }
        String sessionId = RequestCtx.currentSessionId();
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        HELPED_KEYS_BY_SESSION
                .computeIfAbsent(sessionId, ignored -> ConcurrentHashMap.newKeySet())
                .add(toolKey.trim());
    }

    public static boolean hasHelp(String toolKey) {
        if (toolKey == null || toolKey.isBlank()) {
            return false;
        }
        String sessionId = RequestCtx.currentSessionId();
        if (sessionId == null || sessionId.isBlank()) {
            return false;
        }
        Set<String> helped = HELPED_KEYS_BY_SESSION.get(sessionId);
        return helped != null && helped.contains(toolKey.trim());
    }

    public static String requireHelpMessage(String toolKey, boolean zh) {
        if (zh) {
            return "Error: 请先对 tool_key=\"" + toolKey + "\" 调用 mcp_help，"
                    + "确认 inputSchema 与 required 字段后再 mcp_call。";
        }
        return "Error: Call mcp_help(tool_key=\"" + toolKey
                + "\") first to load inputSchema and required fields before mcp_call.";
    }

    public static void clearSession(String sessionId) {
        if (sessionId != null && !sessionId.isBlank()) {
            HELPED_KEYS_BY_SESSION.remove(sessionId);
        }
    }

    static void clearForTest() {
        HELPED_KEYS_BY_SESSION.clear();
    }
}
