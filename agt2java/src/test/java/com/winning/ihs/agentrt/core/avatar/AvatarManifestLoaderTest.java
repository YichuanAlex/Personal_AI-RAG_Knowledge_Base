package com.winning.ihs.agentrt.core.avatar;

import com.winning.ihs.agentrt.core.digitalspace.AvatarSpaceScanner;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AvatarManifestLoaderTest {

    @TempDir
    Path tempDir;

    @Test
    void loadsManifestWithInstanceIdAndPolicies() throws IOException {
        Path avatarDir = tempDir.resolve("avatar-1779368195637612-repo");
        Path dotAgent = avatarDir.resolve(".agent");
        Files.createDirectories(dotAgent);
        Files.writeString(dotAgent.resolve("manifest.yaml"), """
            instance_id: "1779368195637612"
            display_name: 患者随访分身
            mode: primary
            model: wxp-dashscope/glm-5.1
            tools:
              allow: [read, skill]
              deny: [bash]
              ask: []
            skills:
              allow: []
              deny: []
              ask: [skill_consultation]
            mcp:
              allow: {}
              deny: {}
              ask:
                mdt-clinical: ["*"]
            a2ui:
              allow: []
              deny: []
              ask: [outpatient_records]
            """);
        Files.writeString(dotAgent.resolve("SOUL.md"), "# soul\n耐心细致");
        Files.writeString(dotAgent.resolve("IDENTITY.md"), "# id\n随访助手");
        Files.writeString(dotAgent.resolve("AGENTS.md"), "# rules\n禁止编造检验结果");
        Files.writeString(dotAgent.resolve("USER.md"), "# user\n面向患者");

        AvatarSpaceScanner.Entry entry = new AvatarSpaceScanner.Entry(
                avatarDir.getFileName().toString(),
                dotAgent.resolve("manifest.yaml"),
                false,
                true);

        var info = AvatarManifestLoader.load(entry, "usr_test");
        assertThat(info).isNotNull();
        assertThat(info.getName()).isEqualTo("1779368195637612");
        assertThat(info.getDisplayName()).isEqualTo("患者随访分身");
        assertThat(info.getTools().getAllow()).contains("read");
        assertThat(info.getSkills().getAsk()).contains("skill_consultation");
        assertThat(info.getMcp().getAsk()).containsKey("mdt-clinical");
        assertThat(info.getPrompt()).contains("随访助手");
        assertThat(info.getPrompt()).contains("禁止编造检验结果");
    }

    @Test
    void scannerPrefersManifestYaml() throws IOException {
        Path userRepo = tempDir.resolve("users/tester_user");
        Path avatarDir = userRepo.resolve("avatar-1");
        Files.createDirectories(avatarDir.resolve(".agent"));
        Files.writeString(avatarDir.resolve(".agent/manifest.yaml"), """
            instance_id: "1"
            display_name: 分身
            """);
        Files.writeString(avatarDir.resolve(".agent/legacy.md"), """
            ---
            display_name: 不应使用
            ---
            """);

        List<AvatarSpaceScanner.Entry> entries = AvatarSpaceScanner.scan(userRepo);
        assertThat(entries).hasSize(1);
        assertThat(entries.get(0).manifest()).isTrue();
        assertThat(entries.get(0).configFile().getFileName().toString()).isEqualTo("manifest.yaml");
    }
}
