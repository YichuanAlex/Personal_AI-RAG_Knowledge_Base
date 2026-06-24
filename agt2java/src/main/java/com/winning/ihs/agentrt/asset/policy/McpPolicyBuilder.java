package com.winning.ihs.agentrt.asset.policy;

import java.util.List;

/**
 * MCP 服务策略构建器，用于构造 McpPolicy 对象。
 * 定义 MCP 服务端的允许、拒绝和需确认策略列表。
 */
public class McpPolicyBuilder {
    private List<String> allow;
    private List<String> deny;
    private List<String> ask;

    public McpPolicyBuilder allow(List<String> allow) { this.allow = allow; return this; }
    public McpPolicyBuilder deny(List<String> deny) { this.deny = deny; return this; }
    public McpPolicyBuilder ask(List<String> ask) { this.ask = ask; return this; }

    public McpPolicy build() {
        McpPolicy mp = new McpPolicy();
        mp.setAllow(allow);
        mp.setDeny(deny);
        mp.setAsk(ask);
        return mp;
    }
}
