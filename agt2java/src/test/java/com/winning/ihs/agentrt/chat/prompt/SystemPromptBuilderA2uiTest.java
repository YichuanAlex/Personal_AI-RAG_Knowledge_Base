package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.asset.bundle.RuntimeAssetsLoader;

import com.winning.ihs.agentrt.asset.agent.AgentService;
import com.winning.ihs.agentrt.chat.service.ChatTemplate;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SystemPromptBuilderA2uiTest {

    @TempDir
    Path tempDir;

    private String originalRepoRoot;
    private String originalSystemUrl;

    @BeforeEach
    void saveConfig() {
        if (AgentService.INSTANCE == null) {
            new AgentService();
        }
        AgentRTProp props = AgentRTProp.INSTANCE;
        originalRepoRoot = props.getDgSpace().getRepoRoot();
        originalSystemUrl = props.getDgSpace().getSystem().getUrl();
        props.getDgSpace().getSystem().setUrl(null);
        props.getDgSpace().getAgents().setUrl(null);
        props.getDgSpace().getDoppel().setBaseUrl(null);
    }

    @AfterEach
    void restoreConfig() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.getDgSpace().setRepoRoot(originalRepoRoot);
        props.getDgSpace().getSystem().setUrl(originalSystemUrl);
    }

    @Test
    void buildSystemPromptSegmentsIncludesA2uiBlocks() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(tempDir.toString());
        props.getDgSpace().setRepoRoot("dspace");

        Path form = tempDir.resolve("dspace/system/a2ui/catalog_form.json");
        Files.createDirectories(form.getParent());
        Files.writeString(form, """
                {
                  "formId": "catalog_form",
                  "surfaceId": "catalog_form",
                  "catalogMeta": { "mode": "blocking", "description": "catalog test" },
                  "components": [],
                  "data": {}
                }
                """);

        RuntimeAssetsLoader.loadMergedForCurrentRequest();

        ChatTemplate template = new ChatTemplate();
        template.setAgentName(AgentRTProp.INSTANCE.getDefaultAgent());
        template.setSystemPrompt("base system");

        List<String> segments = SystemPromptBuilder.buildSystemPromptSegments(template, "gpt-4", null);
        String joined = String.join("\n", segments);

        assertThat(joined).contains("<a2ui-channel-rules>");
        assertThat(joined).contains("<a2ui-form-catalog>");
        assertThat(joined).contains("catalog_form");
    }
}
