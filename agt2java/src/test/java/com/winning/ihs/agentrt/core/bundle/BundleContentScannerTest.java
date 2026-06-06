package com.winning.ihs.agentrt.core.bundle;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class BundleContentScannerTest {

    @TempDir
    Path tempDir;

    private String originalRootDir;
    private String originalRepoRoot;
    private String originalUsersBaseUrl;

    @BeforeEach
    void saveConfig() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        originalRootDir = props.getRootDir();
        originalRepoRoot = props.getDgSpace().getRepoRoot();
        originalUsersBaseUrl = props.getDgSpace().getDoppel().getBaseUrl();
    }

    @AfterEach
    void restoreConfig() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(originalRootDir);
        props.getDgSpace().setRepoRoot(originalRepoRoot);
        props.getDgSpace().getDoppel().setBaseUrl(originalUsersBaseUrl);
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

        BundleContentScanner scanner = new BundleContentScanner();
        var entries = scanner.scanSkillRoots(skillsRoot, "system", 0);

        assertThat(entries).hasSize(1);
        assertThat(entries.get(0).getName()).isEqualTo("mdt-admission");
        assertThat(BundleContentScanner.inferSkillName(entries.get(0).getFilePath())).isEqualTo("mdt-admission");
    }
}
