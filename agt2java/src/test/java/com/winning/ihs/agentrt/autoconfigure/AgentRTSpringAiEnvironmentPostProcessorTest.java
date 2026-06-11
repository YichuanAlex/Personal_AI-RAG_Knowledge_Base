package com.winning.ihs.agentrt.autoconfigure;

import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.MapPropertySource;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;

class AgentRTSpringAiEnvironmentPostProcessorTest {

    private final AgentRTSpringAiEnvironmentPostProcessor processor = new AgentRTSpringAiEnvironmentPostProcessor();

    @Test
    void bridgesProviderApiKeyToSpringAi() {
        var env = new MockEnvironment();
        env.getPropertySources().addLast(new MapPropertySource("test", java.util.Map.of(
                "agentrt.provider.wxp-dashscope.options.apiKey", "sk-test-key"
        )));

        processor.postProcessEnvironment(env, new SpringApplication());

        assertThat(env.getProperty("spring.ai.openai.api-key")).isEqualTo("sk-test-key");
        assertThat(env.getProperty("spring.ai.openai.audio.speech.api-key")).isEqualTo("sk-test-key");
        assertThat(env.getProperty("spring.ai.openai.embedding.api-key")).isEqualTo("sk-test-key");
    }

    @Test
    void bridgesMcpServerConfig() {
        var env = new MockEnvironment();
        env.getPropertySources().addLast(new MapPropertySource("test", java.util.Map.of(
                "agentrt.mcp-server.enabled", "true",
                "agentrt.mcp-server.protocol", "STATELESS",
                "agentrt.mcp-server.name", "test-mcp"
        )));

        processor.postProcessEnvironment(env, new SpringApplication());

        assertThat(env.getProperty("spring.ai.mcp.server.enabled")).isEqualTo("true");
        assertThat(env.getProperty("spring.ai.mcp.server.protocol")).isEqualTo("STATELESS");
        assertThat(env.getProperty("spring.ai.mcp.server.name")).isEqualTo("test-mcp");
    }

    @Test
    void fallsBackWhenApiKeyMissing() {
        var env = new MockEnvironment();

        processor.postProcessEnvironment(env, new SpringApplication());

        assertThat(env.getProperty("spring.ai.openai.api-key")).isEqualTo("sk-agentrt-unconfigured");
    }
}
