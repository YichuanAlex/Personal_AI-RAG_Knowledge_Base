package com.winning.ihs.agentrt.tools.mem;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class MemoryToolSupportTest {

    @AfterEach
    void resetForceEnabled() {
        MemoryToolSupport.setForceEnabled(null);
    }

    @Test
    void memoryToolReturns403WhenDisabled() {
        MemoryToolSupport.setForceEnabled(false);
        MemoryTool tool = new MemoryTool();

        Map<String, Object> result = tool.memorySearch("hello", null, null, null, null);

        assertThat(result).containsEntry("code", 403);
        assertThat(result.get("message").toString()).contains("memory.enabled=false");
    }

    @Test
    void defaultAskTemplateOmitsMemoryToolsWhenDisabled() {
        MemoryToolSupport.setForceEnabled(false);
        assertThat(com.winning.ihs.agentrt.chat.core.PromptTemplate.defaultAsk().getEnabledTools())
                .doesNotContain("memory_search", "memory_write");
    }

    @Test
    void defaultAskTemplateIncludesMemoryToolsWhenEnabled() {
        MemoryToolSupport.setForceEnabled(true);
        assertThat(com.winning.ihs.agentrt.chat.core.PromptTemplate.defaultAsk().getEnabledTools())
                .contains("memory_search", "memory_write");
    }

    @Test
    void askAgentOmitsMemoryAllowWhenDisabled() {
        MemoryToolSupport.setForceEnabled(false);
        var ask = com.winning.ihs.agentrt.core.agents.AskAgent.build();
        assertThat(ask.getTools().getAllow()).doesNotContain("memory_write", "memory_search");
    }

    @Test
    void askAgentIncludesMemoryAllowWhenEnabled() {
        MemoryToolSupport.setForceEnabled(true);
        var ask = com.winning.ihs.agentrt.core.agents.AskAgent.build();
        assertThat(ask.getTools().getAllow()).contains("memory_write", "memory_search");
    }

    @Test
    void isEnabledFollowsAgentRtPropWhenForceNotSet() {
        MemoryToolSupport.setForceEnabled(null);
        boolean expected = AgentRTProp.INSTANCE.getMemory().isEnabled();
        assertThat(MemoryToolSupport.isEnabled()).isEqualTo(expected);
    }
}
