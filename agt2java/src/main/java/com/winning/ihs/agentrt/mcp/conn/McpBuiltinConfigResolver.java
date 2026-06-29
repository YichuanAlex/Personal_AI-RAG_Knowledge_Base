package com.winning.ihs.agentrt.mcp.conn;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.McpConfig;
import com.winning.ihs.agentrt.mcp.img.ImgRuntimeConfig;
import com.winning.ihs.agentrt.mcp.mail.MailRuntimeConfig;
import com.winning.ihs.agentrt.mcp.server.BuiltinMcpReqtContext;
import com.winning.ihs.agentrt.mcp.tdx.TdxRuntimeConfig;
import com.winning.ihs.agentrt.mcp.tfs.TfsRuntimeConfig;

import java.util.LinkedHashMap;
import java.util.Map;

/** 合并 mcp.yaml 默认 environment 与会话覆盖，供内置 MCP 工具读取。 */
public final class McpBuiltinConfigResolver {

    private McpBuiltinConfigResolver() {
    }

    public static Map<String, String> resolveEnv(String serverId, String sessionId) {
        Map<String, String> merged = new LinkedHashMap<>();
        McpConfig catalog = AgentRTProp.INSTANCE.getMcp().get(serverId);
        if (catalog != null && catalog.getEnvironment() != null) {
            merged.putAll(catalog.getEnvironment());
        }
        SessionMcpAuthContext ctx = SessionMcpAuthService.contextFor(serverId, sessionId);
        if (ctx != null && ctx.env() != null) {
            ctx.env().forEach((k, v) -> {
                if (v != null && !v.isBlank()) {
                    merged.put(k, v);
                }
            });
        }
        return Map.copyOf(merged);
    }

    public static Map<String, String> resolveEnv(String serverId) {
        String sid = BuiltinMcpReqtContext.sessionId();
        if (sid.isBlank() && SessionMcpAuthService.INSTANCE != null) {
            sid = SessionMcpAuthService.INSTANCE.defaultSessionId();
        }
        return resolveEnv(serverId, sid);
    }

    public static TdxRuntimeConfig tdx() {
        return TdxRuntimeConfig.from(resolveEnv(BuiltinMcpIds.TDX));
    }

    public static ImgRuntimeConfig img() {
        return ImgRuntimeConfig.from(resolveEnv(BuiltinMcpIds.IMG));
    }

    public static TfsRuntimeConfig tfs() {
        return TfsRuntimeConfig.from(resolveEnv(BuiltinMcpIds.TFS));
    }

    public static MailRuntimeConfig mail() {
        return MailRuntimeConfig.from(resolveEnv(BuiltinMcpIds.MAIL));
    }
}
