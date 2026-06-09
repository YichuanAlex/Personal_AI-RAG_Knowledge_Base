package com.winning.ihs.agentrt.autoconfigure;

import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.MapPropertySource;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;

class AgentRTSpringAiEnvironmentPostProcessorTest {

    private final AgentRTSpringAiEnvironmentPostProcessor processor = new AgentRTSpringAiEnvironmentPostProcessor();

    @Test
    void bridgesAgentrtOpenAiApiKeyToSpringAi() {
        var env = new MockEnvironment();
        env.getPropertySources().addLast(new MapPropertySource("test", java.util.Map.of(
                "agentrt.llm.openai.api-key", "sk-test-key",
                "agentrt.llm.openai.base-url", "https://example.com/v1"
        )));

        processor.postProcessEnvironment(env, new SpringApplication());

        assertThat(env.getProperty("spring.ai.openai.api-key")).isEqualTo("sk-test-key");
        assertThat(env.getProperty("spring.ai.openai.speech.api-key")).isEqualTo("sk-test-key");
        assertThat(env.getProperty("spring.ai.openai.base-url")).isEqualTo("https://example.com/v1");
    }

    @Test
    void fallsBackWhenApiKeyMissing() {
        var env = new MockEnvironment();

        processor.postProcessEnvironment(env, new SpringApplication());

        assertThat(env.getProperty("spring.ai.openai.api-key")).isEqualTo("sk-agentrt-unconfigured");
        assertThat(env.getProperty("spring.ai.openai.speech.api-key")).isEqualTo("sk-agentrt-unconfigured");
    }
}
