package com.winning.ihs.agentrt.asset.policy;

import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.builtin.PlanAgent;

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
                        .allow(List.of("*"))
                        .build())
                .options(Map.of())
                .build();

        assertThat(AgentResourceAllow.actionForResource(coordinator, "mcp_call"))
                .isEqualTo(AgentResourceAllow.Action.ALLOW);
        assertThat(AgentResourceAllow.actionForResource(coordinator, "mcp_help"))
                .isEqualTo(AgentResourceAllow.Action.ALLOW);
        assertThat(AgentResourceAllow.actionForResource(coordinator, "skill"))
                .isEqualTo(AgentResourceAllow.Action.ALLOW);
        assertThat(AgentResourceAllow.actionForResource(coordinator, "bash"))
                .isEqualTo(AgentResourceAllow.Action.DENY);
    }

    @Test
    void planStillDeniesMcpBridge() {
        assertThat(AgentResourceAllow.actionForResource(PlanAgent.build().info(), "mcp_call"))
                .isEqualTo(AgentResourceAllow.Action.DENY);
    }
}
