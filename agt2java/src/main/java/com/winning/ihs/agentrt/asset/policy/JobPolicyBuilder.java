package com.winning.ihs.agentrt.asset.policy;

import java.util.List;

public class JobPolicyBuilder {

    private List<String> allow;
    private List<String> deny;
    private List<String> ask;

    public JobPolicyBuilder allow(List<String> allow) { this.allow = allow; return this; }
    public JobPolicyBuilder deny(List<String> deny) { this.deny = deny; return this; }
    public JobPolicyBuilder ask(List<String> ask) { this.ask = ask; return this; }

    public JobPolicy build() {
        JobPolicy p = new JobPolicy();
        p.setAllow(allow);
        p.setDeny(deny);
        p.setAsk(ask);
        return p;
    }
}
