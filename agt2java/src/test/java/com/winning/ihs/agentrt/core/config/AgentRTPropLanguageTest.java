package com.winning.ihs.agentrt.core.config;

import com.winning.ihs.agentrt.asset.builtin.AskAgent;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class AgentRTPropLanguageTest {

    private String originalLanguage;

    @BeforeEach
    void save() {
        originalLanguage = AgentRTProp.INSTANCE.getLanguage();
    }

    @AfterEach
    void restore() {
        AgentRTProp.INSTANCE.setLanguage(originalLanguage);
    }

    @ParameterizedTest
    @ValueSource(strings = {"zh", "ZH", "Zh", " zh ", "zh-CN", "zh_CN", "zh-Hans"})
    void normalizeChineseVariants(String input) {
        assertThat(AgentRTProp.normalizeLanguage(input)).isEqualTo("zh");
        AgentRTProp.INSTANCE.setLanguage(input);
        assertThat(AgentRTProp.INSTANCE.getLanguage()).isEqualTo("zh");
        assertThat(AgentRTProp.INSTANCE.isZh()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "EN", " en ", "en-US", "en_GB"})
    void normalizeEnglishVariants(String input) {
        assertThat(AgentRTProp.normalizeLanguage(input)).isEqualTo("en");
        AgentRTProp.INSTANCE.setLanguage(input);
        assertThat(AgentRTProp.INSTANCE.isEn()).isTrue();
        assertThat(AgentRTProp.INSTANCE.isZh()).isFalse();
    }

    @Test
    void blankLanguageDefaultsToEn() {
        assertThat(AgentRTProp.normalizeLanguage(null)).isEqualTo("en");
        assertThat(AgentRTProp.normalizeLanguage("   ")).isEqualTo("en");
        AgentRTProp.INSTANCE.setLanguage("  ");
        assertThat(AgentRTProp.INSTANCE.getLanguage()).isEqualTo("en");
    }

    @Test
    @Disabled("MemoryToolSupport ClassNotFoundException")
    void askAgentPromptFollowsNormalizedLanguage() {
        AgentRTProp.INSTANCE.setLanguage("ZH");
        AgentInfo ask = AskAgent.build().info();
        assertThat(ask.getPrompt()).contains("Ask 模式");

        AgentRTProp.INSTANCE.setLanguage("en");
        AgentInfo askEn = AskAgent.build().info();
        assertThat(askEn.getPrompt()).contains("Ask mode");
    }
}
