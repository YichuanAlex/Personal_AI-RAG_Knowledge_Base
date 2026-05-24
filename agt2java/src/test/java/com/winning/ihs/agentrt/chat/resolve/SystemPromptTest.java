package com.winning.ihs.agentrt.chat.resolve;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SystemPromptTest {

    @Test
    void providerCodexPromptContainsChartRules() {
        AgentRTProp.INSTANCE.setLanguage("en");
        String prompt = SystemPrompt.provider("gpt-5").get(0);
        assertThat(prompt).contains("## Chart Rendering (IMPORTANT)");
        assertThat(prompt).contains("```chart:<type>");
        assertThat(prompt).contains("Supported types: bar, pie, line, radar");
    }

    @Test
    void providerCodexPromptContainsChineseChartRulesWhenLanguageZh() {
        AgentRTProp.INSTANCE.setLanguage("zh");
        String prompt = SystemPrompt.provider("gpt-5").get(0);
        assertThat(prompt).contains("## 图表渲染（重要）");
        assertThat(prompt).contains("```chart:<type>");
        assertThat(prompt).contains("支持类型：bar、pie、line、radar");
    }
}
