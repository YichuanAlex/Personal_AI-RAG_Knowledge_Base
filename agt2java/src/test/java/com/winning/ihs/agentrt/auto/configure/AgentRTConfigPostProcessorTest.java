package com.winning.ihs.agentrt.auto.configure;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;

class AgentRTConfigPostProcessorTest {

    private final AgentRTConfigPostProcessor processor = new AgentRTConfigPostProcessor();

    @Test
    void loadsDefaultAndModePropertiesFromClasspath() {
        var env = new MockEnvironment();
        processor.postProcessEnvironment(env, new SpringApplication());

        assertThat(env.getProperty("agentrt.enabled")).isEqualTo("true");
        assertThat(env.getProperty("agentrt.datasource.url"))
                .isEqualTo("jdbc:postgresql://127.0.0.1:5432/agserver");
        assertThat(env.getProperty("spring.application.name")).isEqualTo("agentrt");
        assertThat(env.getProperty("agentrt.mode")).isEqualTo("standalone");
        assertThat(env.getProperty("agentrt.memory.enabled")).isEqualTo("false");
        assertThat(AgentRTProp.INSTANCE.getMemory().isEnabled()).isFalse();
        assertThat(AgentRTProp.INSTANCE.getMemory().getEmbedding().isEnabled()).isFalse();
        // Schedule config replaced with jobs config in new memory API
        assertThat(AgentRTProp.INSTANCE.getMemory().getJobs().getMaintain().isEnabled()).isTrue();
        assertThat(AgentRTProp.INSTANCE.getEnabledProviders())
                .containsExactly("wxp-dashscope", "embedding-bge");
    }
}
