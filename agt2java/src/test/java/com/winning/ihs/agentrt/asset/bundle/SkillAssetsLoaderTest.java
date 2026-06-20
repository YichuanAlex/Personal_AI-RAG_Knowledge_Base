package com.winning.ihs.agentrt.asset.bundle;

import com.winning.ihs.agentrt.core.skills.SkillFileParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class SkillAssetsLoaderTest {

    @TempDir
    Path tempDir;

    @Test
    void loadsSkillPackageLayout() throws Exception {
        Path bundleRoot = tempDir.resolve("system");
        Path skillDir = bundleRoot.resolve("skills/mdt-admission/package");
        Files.createDirectories(skillDir);
        Files.writeString(skillDir.resolve("SKILL.md"), """
                ---
                name: mdt-admission
                description: admission skill
                ---
                body
                """);

        var skills = SkillAssetsLoader.load(bundleRoot, "system");

        assertThat(skills).hasSize(1);
        assertThat(skills.get(0).getName()).isEqualTo("mdt-admission");
        assertThat(new SkillFileParser().inferNameFromFile(skillDir.resolve("SKILL.md"))).isEqualTo("mdt-admission");
    }
}
