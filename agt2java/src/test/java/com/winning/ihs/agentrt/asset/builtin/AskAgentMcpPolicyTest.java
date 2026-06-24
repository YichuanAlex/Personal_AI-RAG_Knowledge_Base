package com.winning.ihs.agentrt.asset.builtin;

import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.policy.AgentResourceAllow;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AskAgentMcpPolicyTest {

    @Test
    void askAllowsMcpDiscoveryTools() {
        AgentInfo ask = AskAgent.build().info();
        assertThat(AgentResourceAllow.actionForResource(ask, "mcp_help"))
                .isEqualTo(AgentResourceAllow.Action.ALLOW);
        assertThat(AgentResourceAllow.actionForResource(ask, "mcp_call"))
                .isEqualTo(AgentResourceAllow.Action.ALLOW);
    }
}
