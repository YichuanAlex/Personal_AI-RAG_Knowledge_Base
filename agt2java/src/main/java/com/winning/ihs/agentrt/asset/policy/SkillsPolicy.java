package com.winning.ihs.agentrt.asset.policy;

import java.util.List;

/**
 * 技能权限策略 — mirrors TS AgentInfo.skills 1:1。
 *
 * 控制智能体对技能的访问权限。
 * allow/deny/ask 列表中的项是技能名。
 */
public class SkillsPolicy implements com.winning.ihs.agentrt.asset.policy.ListPolicy {

    private List<String> allow; // 允许访问的技能列表
    private List<String> deny; // 拒绝访问的技能列表
    private List<String> ask; // 需询问确认的技能列表

    public SkillsPolicy() { }

    public List<String> getAllow() { return this.allow; }
    public void setAllow(List<String> allow) { this.allow = allow; }
    public List<String> getDeny() { return this.deny; }
    public void setDeny(List<String> deny) { this.deny = deny; }
    public List<String> getAsk() { return this.ask; }
    public void setAsk(List<String> ask) { this.ask = ask; }

    public static SkillsPolicyBuilder builder() { return new SkillsPolicyBuilder(); }
}