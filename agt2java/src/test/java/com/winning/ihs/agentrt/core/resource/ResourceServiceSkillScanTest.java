package com.winning.ihs.agentrt.core.resource;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.skills.SkillService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class ResourceServiceSkillScanTest {

    @TempDir
    Path tempDir;

    private String originalRepoRoot;
    private String originalSystemUrl;

    @BeforeEach
    void saveConfig() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        originalRepoRoot = props.getDigitalSpace().getRepoRoot();
        originalSystemUrl = props.getDigitalSpace().getSystem().getUrl();
        props.getDigitalSpace().getSystem().setUrl(null);
        props.getDigitalSpace().getAgents().setUrl(null);
        props.getDigitalSpace().getDoppel().setBaseUrl(null);
    }

    @AfterEach
    void restoreConfig() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.getDigitalSpace().setRepoRoot(originalRepoRoot);
        props.getDigitalSpace().getSystem().setUrl(originalSystemUrl);
        if (SkillService.INSTANCE != null) {
            SkillService.INSTANCE.invalidateCache();
        }
    }

    @Test
    void isDigitalSpaceEnabledWhenLocalRepoRootExists() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(tempDir.toString());
        props.getDigitalSpace().setRepoRoot("dspace");
        props.getDigitalSpace().getDoppel().setLocal("doppel");
        Files.createDirectories(tempDir.resolve("dspace/system"));

        assertThat(ResourceService.isDigitalSpaceEnabled()).isTrue();
    }

    @Test
    void scanAllFindsSkillsUnderRepoRootWhenResourceDirExists() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(tempDir.toString());
        props.getDigitalSpace().setRepoRoot("dspace");
        props.getDigitalSpace().getDoppel().setLocal("doppel");

        Path system = tempDir.resolve("dspace/system");
        Files.createDirectories(system.resolve("resource/mcp"));
        Path skillDir = system.resolve("skills/mdt-admission");
        Files.createDirectories(skillDir);
        Files.writeString(skillDir.resolve("SKILL.md"), """
                ---
                name: mdt-admission
                description: MDT admission
                ---
                body
                """);

        ResourceService service = new ResourceService();
        service.scanAll();

        assertThat(service.listByType(ResourceType.SKILL))
                .extracting(ResourceEntry::getName)
                .contains("mdt-admission");
    }
}
