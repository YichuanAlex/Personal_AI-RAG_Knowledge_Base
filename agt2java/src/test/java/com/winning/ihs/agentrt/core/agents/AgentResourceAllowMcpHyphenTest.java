package com.winning.ihs.agentrt.core.agents;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AgentResourceAllowMcpHyphenTest {

    @Test
    void wildcardMcpPolicyAllowsHyphenatedRuntimeToolId() {
        AgentInfo agent = AgentInfo.builder()
                .name("mdtms")
                .mcp(McpPolicy.builder()
                        .allow(Map.of("*", List.of("*")))
                        .build())
                .build();

        assertThat(AgentResourceAllow.isCallableTool(agent, "mdt_clinical_consultation_application_get"))
                .isTrue();
    }

    @Test
    void hyphenatedMcpServerAllowsSanitizedRuntimeToolId() {
        AgentInfo agent = AgentInfo.builder()
                .name("mdtms")
                .mcp(McpPolicy.builder()
                        .allow(Map.of("mdt-clinical", List.of("*")))
                        .build())
                .build();

        assertThat(AgentResourceAllow.actionForResource(agent, "mdt_clinical_consultation_application_get"))
                .isEqualTo(AgentResourceAllow.Action.ALLOW);
        assertThat(AgentResourceAllow.isCallableTool(agent, "mdt_clinical_consultation_application_get"))
                .isTrue();
    }
}
