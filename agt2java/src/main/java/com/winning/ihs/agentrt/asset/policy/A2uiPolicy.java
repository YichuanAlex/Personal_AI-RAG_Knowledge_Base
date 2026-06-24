package com.winning.ihs.agentrt.asset.policy;

import java.util.List;

/**
 * A2UI 权限策略 — mirrors TS AgentInfo.a2ui 1:1。
 *
 * 控制智能体对 A2UI 表单/交互界面的访问权限。
 * allow/deny/ask 列表中的项是 surfaceId 或 formId。
 */
public class A2uiPolicy {

    private List<String> allow; // 允许访问的 A2UI 表单/交互界面列表
    private List<String> deny; // 拒绝访问的 A2UI 表单/交互界面列表
    private List<String> ask; // 需询问确认的 A2UI 表单/交互界面列表

    public A2uiPolicy() { }

    public List<String> getAllow() { return this.allow; }
    public void setAllow(List<String> allow) { this.allow = allow; }
    public List<String> getDeny() { return this.deny; }
    public void setDeny(List<String> deny) { this.deny = deny; }
    public List<String> getAsk() { return this.ask; }
    public void setAsk(List<String> ask) { this.ask = ask; }

    public static A2uiPolicyBuilder builder() { return new A2uiPolicyBuilder(); }
}