package com.winning.ihs.agentrt.mcp.tdx;

import com.winning.ihs.agentrt.mcp.conn.McpBuiltinConfigResolver;

/** 通达信配置 — 从内置 MCP 连接器默认 + 会话覆盖解析。 */
public final class TdxConfig {

    private TdxConfig() {
    }

    public static TdxRuntimeConfig getInstance() {
        return McpBuiltinConfigResolver.tdx();
    }
}
