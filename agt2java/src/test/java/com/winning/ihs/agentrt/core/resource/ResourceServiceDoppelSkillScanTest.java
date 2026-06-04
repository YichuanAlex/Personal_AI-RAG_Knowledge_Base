package com.winning.ihs.agentrt.core.resource;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class ResourceServiceDoppelSkillScanTest {

    @TempDir
    Path tempDir;

    private String originalRepoRoot;

    @BeforeEach
    void saveConfig() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        originalRepoRoot = props.getDigitalSpace().getRepoRoot();
        props.getDigitalSpace().getSystem().setUrl(null);
        props.getDigitalSpace().getAgents().setUrl(null);
        props.getDigitalSpace().getDoppel().setBaseUrl(null);
    }

    @AfterEach
    void restoreConfig() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.getDigitalSpace().setRepoRoot(originalRepoRoot);
    }

    @Test
    void scanAllFindsSkillsUnderDoppelAvatarDotAgent() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(tempDir.toString());
        props.getDigitalSpace().setRepoRoot("dspace");
        props.getDigitalSpace().getDoppel().setLocal("doppel");

        Path skillDir = tempDir.resolve("dspace/doppel/admin/emrwriter/.agent/skills/medical-record-drafting");
        Files.createDirectories(skillDir);
        Files.writeString(skillDir.resolve("SKILL.md"), """
                ---
                name: medical-record-drafting
                description: draft
                ---
                body
                """);

        ResourceService service = new ResourceService();
        service.scanAll();

        assertThat(service.listByType(ResourceType.SKILL))
                .extracting(ResourceEntry::getName)
                .contains("medical-record-drafting");
    }
}
