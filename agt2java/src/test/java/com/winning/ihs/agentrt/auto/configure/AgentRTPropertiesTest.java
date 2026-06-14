package com.winning.ihs.agentrt.auto.configure;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

class AgentRTPropertiesTest {

    @Test
    void bindsEmbeddedModeAndBasePath() {
        var source = new MapConfigurationPropertySource();
        source.put("agentrt.mode", "embedded");
        source.put("agentrt.web.base-path", "/agentrt");
        source.put("agentrt.root-dir", "/data/run");

        AgentRTProperties props = new Binder(source)
                .bind("agentrt", AgentRTProperties.class)
                .get();

        assertThat(props.getMode()).isEqualTo(AgentRTDeployMode.EMBEDDED);
        assertThat(props.getWeb().getBasePath()).isEqualTo("/agentrt");
        assertThat(props.getRootDir()).isEqualTo("/data/run");
    }

    @Test
    void standaloneDefaultsEmptyBasePath() {
        AgentRTProperties props = new AgentRTProperties();
        assertThat(props.getMode()).isEqualTo(AgentRTDeployMode.STANDALONE);
        assertThat(props.getWeb().getBasePath()).isEmpty();
    }
}
