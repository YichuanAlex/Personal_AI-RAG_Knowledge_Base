package com.winning.ihs.agentrt.core.digitalspace;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.resource.ResourceRoot;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DigitalSpaceResourceRootsTest {

    @TempDir
    Path tempDir;

    private String originalRepoRoot;

    @BeforeEach
    void setUp() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        originalRepoRoot = props.getDigitalSpace().getRepoRoot();
        props.setRootDir(tempDir.toString());
        props.getDigitalSpace().setRepoRoot("dspace");
        props.getDigitalSpace().getDoppel().setLocal("doppel");
    }

    @AfterEach
    void tearDown() {
        AgentRTProp.INSTANCE.getDigitalSpace().setRepoRoot(originalRepoRoot);
    }

    @Test
    void resolveResourceRootsIncludesSystemAgentAndDoppelAvatar() throws Exception {
        Files.createDirectories(tempDir.resolve("dspace/system/skills"));
        Path agentSkills = tempDir.resolve("dspace/agents/emrqc/.agent/skills");
        Files.createDirectories(agentSkills);
        Path userRepo = tempDir.resolve("dspace/doppel/admin");
        Files.createDirectories(userRepo.resolve("resource/mcp"));
        Path avatarAgent = userRepo.resolve("emrwriter/.agent/skills/s1");
        Files.createDirectories(avatarAgent);
        Files.writeString(avatarAgent.resolve("SKILL.md"), "---\nname: s1\n---\n");

        List<ResourceRoot> roots = DigitalSpaceRuntimeContext.resolveResourceRoots(
                "emrqc", "admin", "emrwriter");

        assertThat(roots).extracting(ResourceRoot::sourceId)
                .contains("system", "agent-emrqc", "doppel-user-admin", "doppel-avatar-emrwriter");
    }
}
