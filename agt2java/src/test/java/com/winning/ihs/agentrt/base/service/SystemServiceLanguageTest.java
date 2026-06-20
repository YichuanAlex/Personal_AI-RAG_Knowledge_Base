package com.winning.ihs.agentrt.base.service;

import com.winning.ihs.agentrt.asset.agent.AgentService;
import com.winning.ihs.agentrt.asset.builtin.AskAgent;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class SystemServiceLanguageTest {

    private String originalLanguage;
    private SystemService systemService;
    private AgentService agentService;

    @BeforeEach
    void setup() {
        originalLanguage = AgentRTProp.INSTANCE.getLanguage();
        if (AgentService.INSTANCE == null) {
            agentService = new AgentService();
        } else {
            agentService = AgentService.INSTANCE;
        }
        systemService = new SystemService();
        agentService.invalidateAgentRegistry();
        agentService.getAgent(AgentRTProp.INSTANCE.getDefaultAgent());
    }

    @AfterEach
    void restore() {
        AgentRTProp.INSTANCE.setLanguage(originalLanguage);
        agentService.invalidateAgentRegistry();
    }

    @Test
    void runtimeLanguageChangeReloadsBuiltInAgentPrompt() {
        AgentRTProp.INSTANCE.setLanguage("en");
        agentService.invalidateAgentRegistry();
        assertThat(agentService.getAgent("ask").info().getPrompt()).contains("Ask mode");

        systemService.updateGlobalConfig(Map.of("language", "ZH"));

        assertThat(AgentRTProp.INSTANCE.getLanguage()).isEqualTo("zh");
        assertThat(agentService.getAgent("ask").info().getPrompt()).contains("Ask 模式");
    }
}
