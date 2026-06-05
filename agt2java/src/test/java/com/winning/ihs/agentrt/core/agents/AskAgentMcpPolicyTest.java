package com.winning.ihs.agentrt.core.agents;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AskAgentMcpPolicyTest {

    @Test
    void askAllowsMcpDiscoveryTools() {
        AgentInfo ask = AskAgent.build();
        assertThat(AgentResourceAllow.actionForResource(ask, "mcp_search"))
                .isEqualTo(AgentResourceAllow.Action.ALLOW);
        assertThat(AgentResourceAllow.actionForResource(ask, "mcp_call"))
                .isEqualTo(AgentResourceAllow.Action.ALLOW);
    }
}
