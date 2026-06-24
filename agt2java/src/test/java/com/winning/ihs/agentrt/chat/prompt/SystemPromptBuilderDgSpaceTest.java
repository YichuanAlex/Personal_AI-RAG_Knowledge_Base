package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.asset.agent.AgentService;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.asset.space.WorkspaceRef;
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

class SystemPromptBuilderDgSpaceTest {

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        if (AgentService.INSTANCE == null) {
            new AgentService();
        }
        RequestCtx.setCurrent("s1", "u1", null);
    }

    @AfterEach
    void tearDown() {
        RequestCtx.clear();
    }

    @Test
    void dgSpaceBlockReferencesCwdNotMaterialsRootAndIncludesFiles() throws Exception {
        Path materials = tempDir.resolve("avatar-a");
        Files.createDirectories(materials);
        Files.writeString(materials.resolve("doc.pdf"), "x");

        RequestCtx.setDgSpaceRef(new WorkspaceRef(
                WorkspaceRef.SpaceType.AVATAR,
                "nutrition_bot",
                materials,
                null,
                "avatar-a",
                "u1"));

        String dgBlock = DgSpacePromptBuilder.buildDgSpaceBlock();
        assertThat(dgBlock).contains("<dgspace>");
        assertThat(dgBlock).doesNotContain("materials_root:");
        assertThat(dgBlock).contains("cwd");
        assertThat(dgBlock).contains("doc.pdf");
        assertThat(dgBlock).contains("runtime_id: nutrition_bot");
        assertThat(dgBlock).doesNotContain(".agent/");
        assertThat(dgBlock).contains("skill");

        String envBlock = EnvPromptBuilder.buildEnvBlock("m1");
        assertThat(envBlock).contains("cwd: " + materials.toAbsolutePath().normalize());
    }

    @Test
    void dgSpaceBlockEmptyWhenUnbound() {
        assertThat(DgSpacePromptBuilder.buildDgSpaceBlock()).isEmpty();
    }

    @Test
    void envCwdAlignsToMaterialsRootWhenBound() throws Exception {
        Path materials = tempDir.resolve("avatar-a");
        Files.createDirectories(materials);

        RequestCtx.setDgSpaceRef(new WorkspaceRef(
                WorkspaceRef.SpaceType.AVATAR,
                "nutrition_bot",
                materials,
                null,
                "avatar-a",
                "u1"));

        String block = EnvPromptBuilder.buildEnvBlock("m1");
        assertThat(block).contains("cwd: " + materials);
    }

    @Test
    void envTopLevelSegmentIncludesDgSpaceWhenBound() throws Exception {
        Path materials = tempDir.resolve("avatar-a");
        Files.createDirectories(materials);
        Files.writeString(materials.resolve("doc.pdf"), "x");

        RequestCtx.setDgSpaceRef(new WorkspaceRef(
                WorkspaceRef.SpaceType.AVATAR,
                "nutrition_bot",
                materials,
                null,
                "avatar-a",
                "u1"));

        AgentRTProp.INSTANCE.setLanguage("zh");
        ChatTemplate template = new ChatTemplate();
        template.setAgentName("build");

        List<String> segments = SystemPromptBuilder.buildSystemPromptSegments(template, "m1", null);
        String env = segments.stream().filter(s -> s.contains("<env>")).findFirst().orElse("");
        String context = segments.stream().filter(s -> s.contains("<agent-identity>")).findFirst().orElse("");

        assertThat(env).contains("<dgspace>");
        assertThat(env).contains("doc.pdf");
        assertThat(context).doesNotContain("<dgspace>");
    }

    @Test
    void envCwdFallsBackToInstanceDirectoryWhenUnbound() {
        String block = EnvPromptBuilder.buildEnvBlock("m1");
        assertThat(block).contains("cwd: "
                + com.winning.ihs.agentrt.core.project.Instance.directory());
    }
}
