package com.winning.ihs.agentrt.asset.agent;

import com.winning.ihs.agentrt.asset.bundle.BundleAssets;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AgentRuntimeTest {

    @BeforeEach
    void initRegistry() {
        AgentRegistry.init();
    }

    @Test
    void ofBuildAgentHasInfoAndAssets() {
        AgentInfo buildInfo = AgentRegistry.get("build");
        Agent agent = Agent.of(buildInfo);

        assertThat(agent).isNotNull();
        assertThat(agent.name()).isEqualTo("build");
        assertThat(agent.info()).isSameAs(buildInfo);
        assertThat(agent.assets()).isNotNull();
        assertThat(agent.assets()).isInstanceOf(BundleAssets.class);
    }

    @Test
    void resolveReturnsNullForUnknownAgent() {
        assertThat(Agent.resolve("does_not_exist")).isNull();
    }

    @Test
    void resolveUsesAgentService() {
        Agent agent = Agent.resolve("build");
        assertThat(agent).isNotNull();
        assertThat(agent.info().getName()).isEqualTo("build");
    }

    @Test
    void getStillReturnsInfoOnlyForTsCompat() {
        assertThat(Agent.get("build")).isNotNull();
        assertThat(Agent.get("build").getName()).isEqualTo("build");
    }
}
