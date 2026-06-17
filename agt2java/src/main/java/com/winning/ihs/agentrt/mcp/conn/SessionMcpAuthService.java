package com.winning.ihs.agentrt.mcp.conn;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 会话级 MCP 凭据缓存 — 对齐 SessionRestAuthService。 */
@Service
public class SessionMcpAuthService {

    public static volatile SessionMcpAuthService INSTANCE;

    private final ConcurrentHashMap<String, ConcurrentHashMap<String, SessionMcpAuthContext>> bySession =
            new ConcurrentHashMap<>();

    public SessionMcpAuthService() {
        INSTANCE = this;
    }

    public void save(String sessionId, String serverId, Map<String, String> env) {
        if (sessionId == null || sessionId.isBlank() || serverId == null || serverId.isBlank()) {
            return;
        }
        Map<String, String> normalized = new LinkedHashMap<>();
        if (env != null) {
            env.forEach((k, v) -> {
                if (k != null && v != null) {
                    normalized.put(k.trim(), v);
                }
            });
        }
        SessionMcpAuthContext ctx = new SessionMcpAuthContext(
                serverId.trim(), Map.copyOf(normalized), System.currentTimeMillis());
        bySession.computeIfAbsent(sessionId.trim(), k -> new ConcurrentHashMap<>())
                .put(serverId.trim(), ctx);
    }

    public static SessionMcpAuthContext contextFor(String serverId, String sessionId) {
        if (INSTANCE == null || sessionId == null || sessionId.isBlank()) {
            return null;
        }
        ConcurrentHashMap<String, SessionMcpAuthContext> bucket = INSTANCE.bySession.get(sessionId.trim());
        return bucket != null ? bucket.get(serverId) : null;
    }

    public Map<String, String> status(String sessionId, String serverId) {
        SessionMcpAuthContext ctx = contextFor(serverId, sessionId);
        Map<String, String> out = new LinkedHashMap<>();
        out.put("serverId", serverId);
        out.put("configured", String.valueOf(ctx != null && ctx.hasRequiredCredentials()));
        return out;
    }

    /** 清除指定会话的所有 MCP 凭据缓存 */
    public void clear(String sessionId) {
        bySession.remove(sessionId);
    }

    /** Tool 调用链无 HTTP 头时，回退 RequestCtx 当前会话。 */
    public String defaultSessionId() {
        return RequestCtx.currentSessionId() != null ? RequestCtx.currentSessionId() : "";
    }
}
