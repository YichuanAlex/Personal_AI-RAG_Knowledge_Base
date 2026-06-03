package com.winning.ihs.agentrt.core.agents;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class McpBuiltinBridgeExemptTest {

    @Test
    void coordinatorLikeAgentAllowsMcpBridgeWithoutWhitelistEntry() {
        AgentInfo coordinator = AgentInfo.builder()
                .name("coordinator")
                .mode("primary")
                .tools(ToolsPolicy.builder()
                        .allow(List.of("read", "skill", "await_surface"))
                        .deny(List.of("*"))
                        .build())
                .mcp(McpPolicy.builder()
                        .allow(Map.of("*", List.of("*")))
                        .build())
                .options(Map.of())
                .build();

        assertThat(AgentResourceAllow.actionForResource(coordinator, "mcp_search"))
                .isEqualTo(AgentResourceAllow.Action.ALLOW);
        assertThat(AgentResourceAllow.actionForResource(coordinator, "mcp_call"))
                .isEqualTo(AgentResourceAllow.Action.ALLOW);
        assertThat(AgentResourceAllow.actionForResource(coordinator, "skill"))
                .isEqualTo(AgentResourceAllow.Action.ALLOW);
        assertThat(AgentResourceAllow.actionForResource(coordinator, "bash"))
                .isEqualTo(AgentResourceAllow.Action.DENY);
    }

    @Test
    void planStillDeniesMcpBridge() {
        assertThat(AgentResourceAllow.actionForResource(PlanAgent.build(), "mcp_search"))
                .isEqualTo(AgentResourceAllow.Action.DENY);
    }
}
