package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.asset.agent.AgentService;
import com.winning.ihs.agentrt.chat.service.ChatTemplate;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.project.Instance;
import com.winning.ihs.agentrt.core.project.InstanceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SystemPromptBuilderOptimizationTest {

    @TempDir
    Path tempDir;

    private String originalLanguage;
    private String originalProjectDir;

    @BeforeEach
    void setup() {
        if (AgentService.INSTANCE == null) {
            new AgentService();
        }
        InstanceContext.clear();
        originalLanguage = AgentRTProp.INSTANCE.getLanguage();
        originalProjectDir = Instance.get().getProjectDirectory();
        AgentRTProp.INSTANCE.setLanguage("zh");
    }

    @AfterEach
    void restore() {
        AgentRTProp.INSTANCE.setLanguage(originalLanguage);
        Instance.get().setProjectDirectory(originalProjectDir);
        InstanceContext.clear();
    }

    @Test
    void contextSegmentDoesNotRepeatProviderPrompt() {
        ChatTemplate template = new ChatTemplate();
        template.setAgentName(AgentRTProp.INSTANCE.getDefaultAgent());
        template.setSystemPrompt("template overlay");

        List<String> segments = SystemPromptBuilder.buildSystemPromptSegments(template, "gpt-4", null);
        assertThat(segments).hasSizeGreaterThanOrEqualTo(2);

        String identity = segments.get(0);
        String context = segments.stream().filter(s -> s.contains("<agent-identity>")).findFirst().orElse("");
        String providerSnippet = ProviderPromptBuilder.provider("unknown-model").get(0);

        int identityCount = countOccurrences(identity, providerSnippet);
        int contextCount = countOccurrences(context, providerSnippet);
        assertThat(identityCount + contextCount).isLessThanOrEqualTo(1);
        assertThat(context).doesNotContain(providerSnippet);
    }

    @Test
    void instructionsAreSeparateSegment() throws Exception {
        Files.writeString(tempDir.resolve("AGENTS.md"), "project rule alpha");
        Instance.get().setProjectDirectory(tempDir.toString());

        ChatTemplate template = new ChatTemplate();
        template.setAgentName(AgentRTProp.INSTANCE.getDefaultAgent());
        template.setSystemPrompt("base");

        List<String> segments = SystemPromptBuilder.buildSystemPromptSegments(template, "gpt-4", null);
        assertThat(segments.stream().anyMatch(s -> s.contains("<instructions>") && s.contains("project rule alpha")))
                .isTrue();
        String context = segments.stream().filter(s -> s.contains("<env>")).findFirst().orElse("");
        assertThat(context).doesNotContain("project rule alpha");
    }

    @Test
    void identityUsesAgentPromptNotTemplateDuplicate() {
        AgentInfo agent = AgentService.INSTANCE.getAgent(AgentRTProp.INSTANCE.getDefaultAgent()).info();
        assertThat(agent).isNotNull();
        String originalPrompt = agent.getPrompt();
        agent.setPrompt("agent identity prompt");
        try {
            ChatTemplate template = new ChatTemplate();
            template.setAgentName(agent.getName());
            template.setMode("primary");
            List<String> segments = SystemPromptBuilder.buildSystemPromptSegments(template, "gpt-4", null);
            assertThat(segments.get(0)).isEqualTo("agent identity prompt");
            String context = segments.stream().filter(s -> s.contains("<env>")).findFirst().orElse("");
            assertThat(context).doesNotContain("agent identity prompt");
            assertThat(template.getSystemPrompt()).isNull();
        } finally {
            agent.setPrompt(originalPrompt);
        }
    }

    private static int countOccurrences(String haystack, String needle) {
        if (haystack == null || needle == null || needle.isEmpty()) {
            return 0;
        }
        int count = 0;
        int idx = 0;
        while ((idx = haystack.indexOf(needle, idx)) >= 0) {
            count++;
            idx += needle.length();
        }
        return count;
    }
}
