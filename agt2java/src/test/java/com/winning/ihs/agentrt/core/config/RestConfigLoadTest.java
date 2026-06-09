package com.winning.ihs.agentrt.core.config;

import com.winning.ihs.agentrt.testsupport.AgentRTPropTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;

/** 验证 agentrt.rest.* 属性经 PropertiesConfigurationBinder 绑定到 AgentRTProp */
class RestConfigLoadTest {

    @BeforeEach
    void bindRestConfig() {
        MockEnvironment env = new MockEnvironment()
                .withProperty("agentrt.rest.enabled", "true")
                .withProperty("agentrt.rest.search-threshold", "20")
                .withProperty("agentrt.rest.call-timeout-ms", "30000")
                .withProperty("agentrt.rest.max-partitions-in-prompt", "30")
                .withProperty("agentrt.rest.circuit-breaker-threshold", "3")
                .withProperty("agentrt.rest.circuit-breaker-cooldown-ms", "60000")
                .withProperty("agentrt.rest.consul.enabled", "true")
                .withProperty("agentrt.rest.consul.host", "172.16.9.104")
                .withProperty("agentrt.rest.consul.port", "8500")
                .withProperty("agentrt.rest.consul.datacenter", "winex-dc1")
                .withProperty("agentrt.rest.sync.enabled", "true")
                .withProperty("agentrt.rest.sync.on-startup", "true")
                .withProperty("agentrt.rest.sync.discover-partitions", "true")
                .withProperty("agentrt.rest.sync.interval-minutes", "360")
                .withProperty("agentrt.mcp-search-threshold", "30")
                .withProperty("agentrt.cli-search-threshold", "30");
        AgentRTPropTestSupport.bindInstance(env);
    }

    @Test
    void restConfigLoadedFromProperties() {
        RestConfig rest = AgentRTProp.INSTANCE.getRest();
        assertThat(rest.isEnabled()).isTrue();
        assertThat(AgentRTProp.INSTANCE.getRestSearchThreshold()).isEqualTo(20);
        assertThat(rest.getCallTimeoutMs()).isEqualTo(30_000);
        assertThat(rest.getMaxPartitionsInPrompt()).isEqualTo(30);
        assertThat(rest.getCircuitBreakerThreshold()).isEqualTo(3);
        assertThat(rest.getCircuitBreakerCooldownMs()).isEqualTo(60_000);
        assertThat(rest.getConsul().isEnabled()).isTrue();
        assertThat(rest.getConsul().getHost()).isEqualTo("172.16.9.104");
        assertThat(rest.getConsul().getPort()).isEqualTo(8500);
        assertThat(rest.getConsul().getDatacenter()).isEqualTo("winex-dc1");
        assertThat(rest.getSync().isEnabled()).isTrue();
        assertThat(rest.getSync().isOnStartup()).isTrue();
        assertThat(rest.getSync().isDiscoverPartitions()).isTrue();
        assertThat(rest.getSync().getIntervalMinutes()).isEqualTo(360);
    }

    @Test
    void mcpCliThresholdsLoadedFromProperties() {
        assertThat(AgentRTProp.INSTANCE.getMcpSearchThreshold()).isEqualTo(30);
        assertThat(AgentRTProp.INSTANCE.getCliSearchThreshold()).isEqualTo(30);
    }
}
