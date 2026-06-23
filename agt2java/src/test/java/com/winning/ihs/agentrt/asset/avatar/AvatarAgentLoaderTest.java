package com.winning.ihs.agentrt.asset.avatar;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AvatarAgentLoaderTest {

    @TempDir
    Path tempDir;

    @Test
    void loadsAgentMdWithInstanceIdAndPersonalityFiles() throws IOException {
        Path avatarDir = tempDir.resolve("emrwrt");
        Path dotAgent = avatarDir.resolve(".agent");
        Files.createDirectories(dotAgent);
        Files.createDirectories(dotAgent.resolve("person"));
        Files.writeString(dotAgent.resolve("agent.md"), """
            ---
            instance_id: "1780394157720909"
            display_name: 病历书写
            mode: primary
            model: wxp-dashscope/glm-5.1
            steps: 30
            tools:
              allow: ["read"]
              deny: [bash]
              ask: []
            ---
            ## 分身名称
            病历书写助手
            """);
        Files.writeString(dotAgent.resolve("person/soul.md"), "专业谨慎");
        Files.writeString(dotAgent.resolve("person/user.md"), "面向医生");
        Files.writeString(dotAgent.resolve("person/rules.md"), "禁止直接写回 EMR");

        AvatarSpaceEntry entry = new AvatarSpaceEntry(
                "emrwrt",
                dotAgent.resolve("agent.md"));

        AvatarInfo info = AvatarAgentLoader.load(entry, "admin");
        assertThat(info).isNotNull();
        assertThat(info.getName()).isEqualTo("1780394157720909");
        assertThat(info.getDisplayName()).isEqualTo("病历书写");
        assertThat(info.getSteps()).isEqualTo(30);
        assertThat(info.getTools().getAllow()).contains("read");
        assertThat(info.getPrompt()).contains("病历书写助手");
        assertThat(info.getPrompt()).contains("专业谨慎");
        assertThat(info.getPrompt()).contains("禁止直接写回 EMR");
        assertThat(info.getPrompt()).contains("## 行为准则");
    }

    @Test
    void scannerUsesAgentMd() throws IOException {
        Path userRepo = tempDir.resolve("doppel/admin");
        Path avatarDir = userRepo.resolve("emrwrt");
        Path dotAgent = avatarDir.resolve(".agent");
        Files.createDirectories(dotAgent.resolve("person"));
        Files.writeString(dotAgent.resolve("agent.md"), """
            ---
            instance_id: "agent-primary"
            display_name: 新结构
            ---
            身份正文
            """);

        List<AvatarSpaceEntry> entries = AvatarSpaceScanner.scan(userRepo);
        assertThat(entries).hasSize(1);
        assertThat(entries.get(0).configFile().getFileName().toString()).isEqualTo("agent.md");
    }
}
