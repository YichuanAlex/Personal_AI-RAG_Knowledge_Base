package com.winning.ihs.agentrt.core.agents;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** plan 模式保持禁止 MCP 发现桥工具。 */
class PlanAgentMcpPolicyTest {

    @Test
    void planDeniesMcpDiscoveryBridgeTools() {
        AgentInfo plan = PlanAgent.build();
        assertThat(AgentResourceAllow.actionForResource(plan, "mcp_search"))
                .isEqualTo(AgentResourceAllow.Action.DENY);
        assertThat(AgentResourceAllow.actionForResource(plan, "mcp_call"))
                .isEqualTo(AgentResourceAllow.Action.DENY);
    }

    @Test
    void planStillDeniesEditAndTask() {
        AgentInfo plan = PlanAgent.build();
        assertThat(AgentResourceAllow.actionForResource(plan, "write"))
                .isEqualTo(AgentResourceAllow.Action.DENY);
        assertThat(AgentResourceAllow.actionForResource(plan, "task"))
                .isEqualTo(AgentResourceAllow.Action.DENY);
    }

    @Test
    void planAllowsPlanFlowBuiltinToolsDespiteMcpWildcardDeny() {
        AgentInfo plan = PlanAgent.build();
        assertThat(AgentResourceAllow.actionForResource(plan, "plan_exit"))
                .isEqualTo(AgentResourceAllow.Action.ALLOW);
        assertThat(AgentResourceAllow.actionForResource(plan, "todo_add"))
                .isEqualTo(AgentResourceAllow.Action.ALLOW);
        assertThat(AgentResourceAllow.actionForResource(plan, "todo_get"))
                .isEqualTo(AgentResourceAllow.Action.ALLOW);
    }
}
