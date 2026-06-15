package com.winning.ihs.agentrt.mcp.server;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.mcp.conn.BuiltinMcpIds;

import java.util.Map;

/** 内置 MCP 进程内直连调用 — 避免 localhost HTTP 丢失会话上下文。 */
public final class BuiltinMcpToolBridge {

    private BuiltinMcpToolBridge() {
    }

    public static boolean handles(String serverId) {
        return BuiltinMcpIds.isBuiltin(serverId) && BuiltinMcpSvrRegistry.isRegistered(serverId);
    }

    public static io.modelcontextprotocol.spec.McpSchema.CallToolResult callTool(
            String serverId, String toolName, Map<String, Object> arguments) {
        String sessionId = RequestCtx.currentSessionId();
        BuiltinMcpReqtContext.setSessionId(sessionId);
        try {
            return BuiltinMcpSvrRegistry.callTool(serverId, toolName, arguments);
        } finally {
            BuiltinMcpReqtContext.clear();
        }
    }
}
