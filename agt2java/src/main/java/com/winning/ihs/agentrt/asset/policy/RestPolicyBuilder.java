package com.winning.ihs.agentrt.asset.policy;

import java.util.List;

public class RestPolicyBuilder {

    private List<String> allow;
    private List<String> deny;
    private List<String> ask;

    public RestPolicyBuilder allow(List<String> allow) { this.allow = allow; return this; }
    public RestPolicyBuilder deny(List<String> deny) { this.deny = deny; return this; }
    public RestPolicyBuilder ask(List<String> ask) { this.ask = ask; return this; }

    public RestPolicy build() {
        RestPolicy p = new RestPolicy();
        p.setAllow(allow);
        p.setDeny(deny);
        p.setAsk(ask);
        return p;
    }
}
