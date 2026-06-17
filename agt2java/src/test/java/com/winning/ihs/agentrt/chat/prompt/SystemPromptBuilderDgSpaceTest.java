package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.dgspace.DgSpaceSpaceRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class SystemPromptBuilderDgSpaceTest {

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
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

        RequestCtx.setDgSpaceRef(new DgSpaceSpaceRef(
                DgSpaceSpaceRef.SpaceType.AVATAR,
                "nutrition_bot",
                materials,
                null,
                "avatar-a",
                "u1"));

        String dgBlock = SystemPromptBuilder.buildDgSpaceBlock();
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
        assertThat(SystemPromptBuilder.buildDgSpaceBlock()).isEmpty();
    }

    @Test
    void envCwdAlignsToMaterialsRootWhenBound() throws Exception {
        Path materials = tempDir.resolve("avatar-a");
        Files.createDirectories(materials);

        RequestCtx.setDgSpaceRef(new DgSpaceSpaceRef(
                DgSpaceSpaceRef.SpaceType.AVATAR,
                "nutrition_bot",
                materials,
                null,
                "avatar-a",
                "u1"));

        String block = EnvPromptBuilder.buildEnvBlock("m1");
        assertThat(block).contains("cwd: " + materials);
    }

    @Test
    void envCwdFallsBackToInstanceDirectoryWhenUnbound() {
        String block = EnvPromptBuilder.buildEnvBlock("m1");
        assertThat(block).contains("cwd: "
                + com.winning.ihs.agentrt.core.project.Instance.directory());
    }

    @Test
    void avatarConflictPolicyInjectedForAvatarAgent() {
        AgentInfo avatar = new AgentInfo();
        avatar.setName("1779368195637612");
        avatar.setPrompt("## 身份设定\n\n随访助手");
        avatar.setOptions(java.util.Map.of("__avatar", java.util.Map.of("instanceId", "1779368195637612")));

        String block = SystemPromptBuilder.buildAvatarConflictPolicyBlock(avatar);
        assertThat(block).contains("<conflict-policy>");
        assertThat(block).contains("AGENTS");
    }

    @Test
    void avatarConflictPolicyEmptyForNonAvatar() {
        AgentInfo agent = new AgentInfo();
        agent.setName("coordinator");
        assertThat(SystemPromptBuilder.buildAvatarConflictPolicyBlock(agent)).isEmpty();
    }
}
