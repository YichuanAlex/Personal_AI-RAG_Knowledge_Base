package com.winning.ihs.agentrt.mcp.mail;

import com.winning.ihs.agentrt.mcp.conn.McpBuiltinConfigResolver;
import org.springframework.stereotype.Component;

/** 邮件配置 — 从内置 MCP 连接器默认 + 会话覆盖解析。 */
@Component
public class MailConfig {

    public MailRuntimeConfig current() {
        return McpBuiltinConfigResolver.mail();
    }
}
