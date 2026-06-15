package com.winning.ihs.agentrt.mcp.server;

/**
 * 内置 MCP HTTP 调用链上的会话上下文（ThreadLocal）。
 * McpClientService 自连 localhost 前置 sessionId；Transport contextExtractor 读取请求头兜底。
 */
public final class BuiltinMcpReqtContext {

    public static final String SESSION_HEADER = "X-AgentRT-Session-Id";

    private static final ThreadLocal<String> SESSION = new ThreadLocal<>();

    private BuiltinMcpReqtContext() {
    }

    public static void setSessionId(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            SESSION.remove();
        } else {
            SESSION.set(sessionId.trim());
        }
    }

    public static String sessionId() {
        String sid = SESSION.get();
        return sid != null ? sid : "";
    }

    public static void clear() {
        SESSION.remove();
    }

    public static Runnable withSession(String sessionId, Runnable action) {
        return () -> {
            String prev = SESSION.get();
            setSessionId(sessionId);
            try {
                action.run();
            } finally {
                if (prev == null) {
                    SESSION.remove();
                } else {
                    SESSION.set(prev);
                }
            }
        };
    }
}
