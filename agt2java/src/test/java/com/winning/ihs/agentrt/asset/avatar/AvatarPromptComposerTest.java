package com.winning.ihs.agentrt.asset.avatar;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class AvatarPromptComposerTest {

    @TempDir
    Path tempDir;

    @Test
    void composeWithIdentityLoadsPersonFiles() throws Exception {
        Path dotAgent = tempDir.resolve(".agent");
        Path person = dotAgent.resolve("person");
        Files.createDirectories(person);
        Files.writeString(person.resolve("user.md"), "面向患者");
        Files.writeString(person.resolve("soul.md"), "耐心细致");
        Files.writeString(person.resolve("rules.md"), "禁止编造检验结果");

        String prompt = AvatarPromptComposer.composeWithIdentity(dotAgent, "## 分身名称\n病历书写助手");

        assertThat(prompt).contains("## 身份设定").contains("病历书写助手");
        assertThat(prompt).contains("## 用户画像").contains("面向患者");
        assertThat(prompt).contains("## 灵魂文件").contains("耐心细致");
        assertThat(prompt).contains("## 行为准则").contains("禁止编造检验结果");
        assertThat(prompt.indexOf("## 身份设定")).isLessThan(prompt.indexOf("## 用户画像"));
        assertThat(prompt.indexOf("## 用户画像")).isLessThan(prompt.indexOf("## 灵魂文件"));
        assertThat(prompt.indexOf("## 灵魂文件")).isLessThan(prompt.indexOf("## 行为准则"));
    }

    @Test
    void composeSkipsEmptyRulesMd() throws Exception {
        Path dotAgent = tempDir.resolve(".agent");
        Path person = dotAgent.resolve("person");
        Files.createDirectories(person);
        Files.writeString(person.resolve("soul.md"), "soul");
        Files.writeString(person.resolve("user.md"), "user");

        String prompt = AvatarPromptComposer.composeWithIdentity(dotAgent, "identity");

        assertThat(prompt).doesNotContain("## 行为准则");
        assertThat(prompt).contains("## 灵魂文件").contains("soul");
    }
}
