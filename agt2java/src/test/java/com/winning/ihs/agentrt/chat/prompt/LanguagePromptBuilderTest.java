package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.asset.agent.AgentService;
import com.winning.ihs.agentrt.chat.service.ChatTemplate;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class LanguagePromptBuilderTest {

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
    void topLevelSegmentIncludesChineseReasoningRuleWhenLanguageZh() {
        AgentRTProp.INSTANCE.setLanguage("zh");

        ChatTemplate template = new ChatTemplate();
        template.setAgentName("build");

        List<String> segments = SystemPromptBuilder.buildSystemPromptSegments(template, "glm-5.1", null);
        String language = segments.stream().filter(s -> s.contains("<output-language>")).findFirst().orElse("");
        String env = segments.stream().filter(s -> s.contains("<env>")).findFirst().orElse("");
        String context = segments.stream().filter(s -> s.contains("<agent-identity>")).findFirst().orElse("");

        assertThat(language).contains("reasoning、thinking、thought");
        assertThat(language).contains("禁止英文自我推理");
        assertThat(env).contains("model:");
        assertThat(context).doesNotContain("<output-language>");
        assertThat(context).doesNotContain("<env>");
        assertThat(segments.indexOf(language)).isLessThan(segments.indexOf(env));
        assertThat(segments.indexOf(env)).isLessThan(segments.indexOf(context));
    }

    @Test
    void topLevelOmitsChineseReasoningRuleWhenLanguageEn() {
        AgentRTProp.INSTANCE.setLanguage("en");

        ChatTemplate template = new ChatTemplate();
        template.setAgentName("build");

        List<String> segments = SystemPromptBuilder.buildSystemPromptSegments(template, "glm-5.1", null);

        assertThat(segments.stream().noneMatch(s -> s.contains("<output-language>"))).isTrue();
        assertThat(segments.stream().noneMatch(s -> s.contains("禁止英文自我推理"))).isTrue();
    }
}
