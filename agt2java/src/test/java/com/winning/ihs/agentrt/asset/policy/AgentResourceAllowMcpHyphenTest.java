package com.winning.ihs.agentrt.asset.policy;

import com.winning.ihs.agentrt.asset.agent.AgentInfo;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.McpConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AgentResourceAllowMcpHyphenTest {

    private Map<String, McpConfig> originalMcp;

    @BeforeEach
    void setUp() {
        originalMcp = new HashMap<>(AgentRTProp.INSTANCE.getMcp());
        McpConfig cfg = new McpConfig();
        cfg.setEnabled(true);
        AgentRTProp.INSTANCE.getMcp().put("mdt-clinical", cfg);
    }

    @AfterEach
    void tearDown() {
        AgentRTProp.INSTANCE.getMcp().clear();
        AgentRTProp.INSTANCE.getMcp().putAll(originalMcp);
    }

    @Test
    void wildcardMcpPolicyAllowsHyphenatedRuntimeToolId() {
        AgentInfo agent = AgentInfo.builder()
                .name("mdtms")
                .mcp(McpPolicy.builder()
                        .allow(List.of("*"))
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
                        .allow(List.of("mdt-clinical"))
                        .build())
                .build();

        assertThat(AgentResourceAllow.actionForResource(agent, "mdt_clinical_consultation_application_get"))
                .isEqualTo(AgentResourceAllow.Action.ALLOW);
        assertThat(AgentResourceAllow.isCallableTool(agent, "mdt_clinical_consultation_application_get"))
                .isTrue();
    }
}
