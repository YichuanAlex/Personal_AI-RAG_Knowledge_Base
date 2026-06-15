package com.winning.ihs.agentrt.tools.srch;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.ToolDiscoveryConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ToolDiscoverySupportTest {

    private ToolDiscoveryConfig originalDiscovery;

    @BeforeEach
    void save() {
        originalDiscovery = AgentRTProp.INSTANCE.getDiscovery();
    }

    @AfterEach
    void restore() {
        AgentRTProp.INSTANCE.setDiscovery(originalDiscovery);
    }

    @Test
    void hiddenFromLlmHidesFamilySearchByDefault() {
        ToolDiscoveryConfig cfg = new ToolDiscoveryConfig();
        cfg.setEnabled(true);
        cfg.setExposeFamilySearch(false);
        cfg.setExposeStatus(false);
        AgentRTProp.INSTANCE.setDiscovery(cfg);

        assertThat(ToolDiscoverySupport.isHiddenFromLlm("mcp_search")).isTrue();
        assertThat(ToolDiscoverySupport.isHiddenFromLlm("rest_search")).isTrue();
        assertThat(ToolDiscoverySupport.isHiddenFromLlm("cli_search")).isTrue();
        assertThat(ToolDiscoverySupport.isHiddenFromLlm("rest_list_services")).isTrue();
        assertThat(ToolDiscoverySupport.isHiddenFromLlm("mcp_status")).isTrue();
        assertThat(ToolDiscoverySupport.isHiddenFromLlm("rest_call")).isFalse();
        assertThat(ToolDiscoverySupport.isHiddenFromLlm("tool_search")).isFalse();
    }

    @Test
    void exposeFamilySearchKeepsLegacySearchVisible() {
        ToolDiscoveryConfig cfg = new ToolDiscoveryConfig();
        cfg.setEnabled(true);
        cfg.setExposeFamilySearch(true);
        AgentRTProp.INSTANCE.setDiscovery(cfg);

        assertThat(ToolDiscoverySupport.isHiddenFromLlm("mcp_search")).isFalse();
    }

    @Test
    void planAgentBlocksFederatedDiscovery() {
        ToolDiscoveryConfig cfg = new ToolDiscoveryConfig();
        cfg.setEnabled(true);
        AgentRTProp.INSTANCE.setDiscovery(cfg);

        com.winning.ihs.agentrt.core.agents.AgentInfo plan = new com.winning.ihs.agentrt.core.agents.AgentInfo();
        plan.setName("plan");
        assertThat(ToolDiscoverySupport.isFederatedDiscoveryActive(plan)).isFalse();
    }
}
