package com.winning.ihs.agentic.modules.dgspace;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DgspaceLocalWincodeServiceAlignTest {

    @Test
    void alignsExistingFrontmatterName() {
        String raw = """
                ---
                name: 163邮箱
                description: 邮件查询
                ---
                # body
                """;
        String aligned = DgspaceLocalWincodeService.alignSkillMdName(raw, "163");
        assertThat(aligned).contains("name: 163\n");
        assertThat(aligned).doesNotContain("name: 163邮箱");
        assertThat(aligned).endsWith("# body\n");
    }

    @Test
    void prependsFrontmatterWhenMissing() {
        String raw = "# WinCode skill without yaml\n";
        String aligned = DgspaceLocalWincodeService.alignSkillMdName(raw, "163");
        assertThat(aligned).startsWith("---\nname: 163\n---\n\n");
        assertThat(aligned).endsWith(raw);
    }
}
