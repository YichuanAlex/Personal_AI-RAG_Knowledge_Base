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
    void planAgentBlocksUnifiedToolSearch() {
        com.winning.ihs.agentrt.asset.agent.AgentInfo plan = new com.winning.ihs.agentrt.asset.agent.AgentInfo();
        plan.setName("plan");
        assertThat(ToolDiscoverySupport.isFederatedDiscoveryActive(plan)).isFalse();
    }
}
