package com.winning.ihs.agentrt.asset.policy;

import java.util.List;

/** REST 资源权限策略 — 控制智能体对 REST 分区/端点的访问。 */
public class RestPolicy implements ListPolicy {

    private List<String> allow;
    private List<String> deny;
    private List<String> ask;

    public RestPolicy() {}

    @Override
    public List<String> getAllow() { return allow; }

    public void setAllow(List<String> allow) { this.allow = allow; }

    @Override
    public List<String> getDeny() { return deny; }

    public void setDeny(List<String> deny) { this.deny = deny; }

    @Override
    public List<String> getAsk() { return ask; }

    public void setAsk(List<String> ask) { this.ask = ask; }

    public static RestPolicyBuilder builder() { return new RestPolicyBuilder(); }
}
