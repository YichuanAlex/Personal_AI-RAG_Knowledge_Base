package com.winning.ihs.agentrt.asset.policy;

import java.util.List;

public class DbPolicyBuilder {

    private List<String> allow;
    private List<String> deny;
    private List<String> ask;

    public DbPolicyBuilder allow(List<String> allow) { this.allow = allow; return this; }
    public DbPolicyBuilder deny(List<String> deny) { this.deny = deny; return this; }
    public DbPolicyBuilder ask(List<String> ask) { this.ask = ask; return this; }

    public DbPolicy build() {
        DbPolicy p = new DbPolicy();
        p.setAllow(allow);
        p.setDeny(deny);
        p.setAsk(ask);
        return p;
    }
}
