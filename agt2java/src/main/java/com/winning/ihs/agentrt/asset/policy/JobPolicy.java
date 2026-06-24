package com.winning.ihs.agentrt.asset.policy;

import java.util.List;

/** 作业定义权限策略 — 控制智能体对 jobs 资源的访问。 */
public class JobPolicy implements ListPolicy {

    private List<String> allow;
    private List<String> deny;
    private List<String> ask;

    public JobPolicy() {}

    @Override
    public List<String> getAllow() { return allow; }

    public void setAllow(List<String> allow) { this.allow = allow; }

    @Override
    public List<String> getDeny() { return deny; }

    public void setDeny(List<String> deny) { this.deny = deny; }

    @Override
    public List<String> getAsk() { return ask; }

    public void setAsk(List<String> ask) { this.ask = ask; }

    public static JobPolicyBuilder builder() { return new JobPolicyBuilder(); }
}
