package com.winning.ihs.agentrt.core.resource;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class ResourceScannerTest {

    @TempDir
    Path tempDir;

    private String originalRootDir;
    private String originalRepoRoot;
    private String originalUsersBaseUrl;

    @BeforeEach
    void saveConfig() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        originalRootDir = props.getDeployment().getRootDir();
        originalRepoRoot = props.getDigitalSpace().getRepoRoot();
        originalUsersBaseUrl = props.getDigitalSpace().getUsers().getBaseUrl();
    }

    @AfterEach
    void restoreConfig() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.getDeployment().setRootDir(originalRootDir);
        props.getDigitalSpace().setRepoRoot(originalRepoRoot);
        props.getDigitalSpace().getUsers().setBaseUrl(originalUsersBaseUrl);
    }

    @Test
    void scansSystemSkillPackageLayout() throws Exception {
        Path skillsRoot = tempDir.resolve("system/skills");
        Path skillDir = skillsRoot.resolve("mdt-admission/package");
        Files.createDirectories(skillDir);
        Files.writeString(skillDir.resolve("SKILL.md"), """
                ---
                name: mdt-admission
                description: admission skill
                ---
                body
                """);

        ResourceScanner scanner = new ResourceScanner();
        var entries = scanner.scanSkillRoots(skillsRoot, "system", 0);

        assertThat(entries).hasSize(1);
        assertThat(entries.get(0).getName()).isEqualTo("mdt-admission");
        assertThat(ResourceScanner.inferSkillName(entries.get(0).getFilePath())).isEqualTo("mdt-admission");
    }
}
