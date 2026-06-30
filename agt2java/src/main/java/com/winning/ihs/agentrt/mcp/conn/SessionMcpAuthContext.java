package com.winning.ihs.agentrt.mcp.conn;

import java.util.Map;

/** 会话级 MCP 连接器凭据 — 按 serverId 分桶。 */
public record SessionMcpAuthContext(
        String serverId,
        Map<String, String> env,
        long updatedAtEpochMs
) {
    public boolean hasRequiredCredentials() {
        if (env == null || env.isEmpty()) {
            return false;
        }
        return switch (serverId) {
            case BuiltinMcpIds.TDX -> nonBlank(env.get("TDX_API_KEY"));
            case BuiltinMcpIds.IMG -> nonBlank(env.get("IMG_MCP_API_KEY"));
            case BuiltinMcpIds.TFS -> nonBlank(env.get("TFS_PAT"));
            case BuiltinMcpIds.MAIL -> nonBlank(env.get("MAIL_SMTP_USER"))
                    && nonBlank(env.get("MAIL_SMTP_PASSWORD"));
            default -> true;
        };
    }

    private static boolean nonBlank(String value) {
        return value != null && !value.isBlank();
    }
}
