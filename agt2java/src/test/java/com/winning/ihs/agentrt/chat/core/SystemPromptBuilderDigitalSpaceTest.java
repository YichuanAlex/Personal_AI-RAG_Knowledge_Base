package com.winning.ihs.agentrt.chat.core;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.digitalspace.DigitalSpaceSpaceRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class SystemPromptBuilderDigitalSpaceTest {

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
    void digitalSpaceBlockIncludesMaterialsRootAndFiles() throws Exception {
        Path materials = tempDir.resolve("avatar-a");
        Files.createDirectories(materials);
        Files.writeString(materials.resolve("doc.pdf"), "x");

        RequestCtx.setDigitalSpaceRef(new DigitalSpaceSpaceRef(
                DigitalSpaceSpaceRef.SpaceType.AVATAR,
                "nutrition_bot",
                materials,
                null,
                "avatar-a",
                "u1"));

        String block = SystemPromptBuilder.buildDigitalSpaceBlock();
        assertThat(block).contains("<digital-space>");
        assertThat(block).contains("materials_root: " + materials.toAbsolutePath().normalize());
        assertThat(block).contains("doc.pdf");
        assertThat(block).contains("runtime_id: nutrition_bot");
        assertThat(block).contains(".agent/");
    }

    @Test
    void digitalSpaceBlockEmptyWhenUnbound() {
        assertThat(SystemPromptBuilder.buildDigitalSpaceBlock()).isEmpty();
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
