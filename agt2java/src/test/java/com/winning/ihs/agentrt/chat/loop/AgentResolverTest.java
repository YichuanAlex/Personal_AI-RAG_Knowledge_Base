package com.winning.ihs.agentrt.chat.loop;

import com.winning.ihs.agentrt.core.config.AgentRTPropTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class AgentResolverTest {

    @AfterEach
    void resetProp() {
        AgentRTPropTestSupport.bindDefaultTestProperties();
    }

    @Test
    void resolveProviderIdMatchesModelWithDottedId() {
        var env = new MockEnvironment()
                .withProperty("agentrt.enabled-providers", "wxp-dashscope")
                .withProperty("agentrt.provider.wxp-dashscope.models.glm-5.1.id", "glm-5.1");
        AgentRTPropTestSupport.bindInstance(env);

        assertThat(AgentResolver.resolveProviderId("glm-5.1")).isEqualTo("wxp-dashscope");
    }

    @Test
    void resolveProviderIdSkipsModelWithNullIdWithoutNpe() {
        var env = new MockEnvironment()
                .withProperty("agentrt.enabled-providers", "wxp-copilot,wxp-dashscope");
        AgentRTPropTestSupport.bindInstance(env);

        assertThatCode(() -> AgentResolver.resolveProviderId("glm-5.1"))
                .doesNotThrowAnyException();
    }
}
