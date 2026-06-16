package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.base.service.AgentService;
import com.winning.ihs.agentrt.chat.service.ChatTemplate;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class OutputLanguagePromptBuilderTest {

    private String originalLanguage;

    @BeforeEach
    void setup() {
        if (AgentService.INSTANCE == null) {
            new AgentService();
        }
        originalLanguage = AgentRTProp.INSTANCE.getLanguage();
    }

    @AfterEach
    void restore() {
        AgentRTProp.INSTANCE.setLanguage(originalLanguage);
    }

    @Test
    void contextSegmentIncludesChineseReasoningRuleWhenLanguageZh() {
        AgentRTProp.INSTANCE.setLanguage("zh");

        ChatTemplate template = new ChatTemplate();
        template.setAgentName("build");

        List<String> segments = SystemPromptBuilder.buildSystemPromptSegments(template, "glm-5.1", null);
        String context = segments.stream().filter(s -> s.contains("<env>")).findFirst().orElse("");

        assertThat(context).contains("<output-language>");
        assertThat(context).contains("reasoning、thinking、thought");
        assertThat(context).contains("禁止英文自我推理");
    }

    @Test
    void contextSegmentOmitsChineseReasoningRuleWhenLanguageEn() {
        AgentRTProp.INSTANCE.setLanguage("en");

        ChatTemplate template = new ChatTemplate();
        template.setAgentName("build");

        List<String> segments = SystemPromptBuilder.buildSystemPromptSegments(template, "glm-5.1", null);
        String context = segments.stream().filter(s -> s.contains("<env>")).findFirst().orElse("");

        assertThat(context).doesNotContain("<output-language>");
        assertThat(context).doesNotContain("禁止英文自我推理");
    }
}
