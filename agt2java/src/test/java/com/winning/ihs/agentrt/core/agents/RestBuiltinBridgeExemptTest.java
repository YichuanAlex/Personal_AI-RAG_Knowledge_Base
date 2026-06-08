package com.winning.ihs.agentrt.core.agents;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class RestBuiltinBridgeExemptTest {

    @Test
    void coordinatorAllowsRestBridgeWithoutWhitelistEntry() {
        AgentInfo coordinator = AgentInfo.builder()
                .name("coordinator")
                .mode("primary")
                .tools(ToolsPolicy.builder()
                        .allow(List.of("read", "skill"))
                        .deny(List.of("*"))
                        .build())
                .options(Map.of())
                .build();

        assertThat(AgentResourceAllow.actionForResource(coordinator, "rest_search"))
                .isEqualTo(AgentResourceAllow.Action.ALLOW);
        assertThat(AgentResourceAllow.actionForResource(coordinator, "rest_help"))
                .isEqualTo(AgentResourceAllow.Action.ALLOW);
        assertThat(AgentResourceAllow.actionForResource(coordinator, "rest_call"))
                .isEqualTo(AgentResourceAllow.Action.ALLOW);
        assertThat(AgentResourceAllow.actionForResource(coordinator, "bash"))
                .isEqualTo(AgentResourceAllow.Action.DENY);
    }

    @Test
    void planDeniesRestBridge() {
        assertThat(AgentResourceAllow.actionForResource(PlanAgent.build(), "rest_search"))
                .isEqualTo(AgentResourceAllow.Action.DENY);
    }
}
