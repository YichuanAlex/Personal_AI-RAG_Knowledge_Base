package com.winning.ihs.agentrt.core.skills;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class SkillReferenceInlinerTest {

    @TempDir
    Path tempDir;

    @Test
    void inlinesTextReferencesWithoutFilesystemPaths() throws Exception {
        Path skillDir = tempDir.resolve("skills/demo");
        Files.createDirectories(skillDir);
        Files.writeString(skillDir.resolve("SKILL.md"), "# Demo");
        Files.writeString(skillDir.resolve("rules.md"), "rule one");
        Files.writeString(skillDir.resolve("MSPA-V2-打分速查.md"), "grade A >= 75");

        StringBuilder content = new StringBuilder();
        SkillReference.appendInlinedReferences(content, skillDir);

        String out = content.toString();
        assertThat(out).contains("<skill_references>");
        assertThat(out).contains("<reference name=\"rules.md\">");
        assertThat(out).contains("rule one");
        assertThat(out).contains("grade A >= 75");
        assertThat(out).doesNotContain(tempDir.toString());
        assertThat(out).doesNotContain(".agent");
    }
}
