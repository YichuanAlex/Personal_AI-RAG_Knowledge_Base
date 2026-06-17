package com.winning.ihs.agentrt.core.config;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** 验证 application.yml 中 rest 段已绑定到 AgentRTProp */
class RestConfigLoadTest {

    @Test
    void restConfigLoadedFromYaml() {
        RestConfig rest = AgentRTProp.INSTANCE.getRest();
        // default properties 中 rest.enabled=false；local profile 可能覆盖
        assertThat(rest.isEnabled()).isFalse();
        assertThat(AgentRTProp.INSTANCE.getRestSearchThreshold()).isEqualTo(20);
        assertThat(rest.getCallTimeoutMs()).isEqualTo(30_000);
        assertThat(rest.getMaxPartitionsInPrompt()).isEqualTo(30);
        assertThat(rest.getCircuitBreakerThreshold()).isEqualTo(3);
        assertThat(rest.getCircuitBreakerCooldownMs()).isEqualTo(60_000);
        assertThat(rest.getConsul().isEnabled()).isTrue();
        assertThat(rest.getConsul().getHost()).isEqualTo("127.0.0.1");
        assertThat(rest.getConsul().getPort()).isEqualTo(8500);
        assertThat(rest.getConsul().getDatacenter()).isEqualTo("winex-dc1");
        assertThat(rest.getSync().isEnabled()).isFalse();
        assertThat(rest.getSync().isOnStartup()).isFalse();
        assertThat(rest.getSync().isDiscoverPartitions()).isTrue();
        assertThat(rest.getSync().getIntervalMinutes()).isEqualTo(360);
    }

    @Test
    void mcpCliThresholdsLoadedFromYaml() {
        assertThat(AgentRTProp.INSTANCE.getMcpSearchThreshold()).isEqualTo(30);
        assertThat(AgentRTProp.INSTANCE.getCliSearchThreshold()).isEqualTo(30);
    }
}
