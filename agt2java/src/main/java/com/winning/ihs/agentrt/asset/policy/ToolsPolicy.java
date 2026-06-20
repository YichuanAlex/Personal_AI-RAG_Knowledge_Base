package com.winning.ihs.agentrt.asset.policy;

import java.util.List;

/**
 * 工具权限策略 — mirrors TS AgentInfo.tools 1:1。
 *
 * 控制智能体对内置工具的访问权限。
 * allow/deny/ask 列表中的项是工具名（如 "bash"、"read"、"edit"）。
 */
public class ToolsPolicy implements com.winning.ihs.agentrt.asset.policy.ListPolicy {

    private List<String> allow; // 允许访问的工具列表
    private List<String> deny; // 拒绝访问的工具列表
    private List<String> ask; // 需询问确认的工具列表

    public ToolsPolicy() { }

    public List<String> getAllow() { return this.allow; }
    public void setAllow(List<String> allow) { this.allow = allow; }
    public List<String> getDeny() { return this.deny; }
    public void setDeny(List<String> deny) { this.deny = deny; }
    public List<String> getAsk() { return this.ask; }
    public void setAsk(List<String> ask) { this.ask = ask; }

    public static ToolsPolicyBuilder builder() { return new ToolsPolicyBuilder(); }
}