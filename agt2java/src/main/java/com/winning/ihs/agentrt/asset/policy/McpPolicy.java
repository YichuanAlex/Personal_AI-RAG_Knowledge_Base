package com.winning.ihs.agentrt.asset.policy;

import java.util.List;

/**
 * MCP 服务权限策略 — mirrors TS AgentInfo.mcp 1:1。
 *
 * 控制智能体对 MCP 服务端的访问权限（仅 server 级，不分配工具级权限）。
 * allow/deny/ask 列表中的项是 MCP 服务器名。
 */
public class McpPolicy implements com.winning.ihs.agentrt.asset.policy.ListPolicy {

    private List<String> allow; // 允许访问的 MCP 服务器列表
    private List<String> deny; // 拒绝访问的 MCP 服务器列表
    private List<String> ask; // 需询问确认的 MCP 服务器列表

    public McpPolicy() { }

    public List<String> getAllow() { return this.allow; }
    public void setAllow(List<String> allow) { this.allow = allow; }
    public List<String> getDeny() { return this.deny; }
    public void setDeny(List<String> deny) { this.deny = deny; }
    public List<String> getAsk() { return this.ask; }
    public void setAsk(List<String> ask) { this.ask = ask; }

    public static McpPolicyBuilder builder() { return new McpPolicyBuilder(); }
}
