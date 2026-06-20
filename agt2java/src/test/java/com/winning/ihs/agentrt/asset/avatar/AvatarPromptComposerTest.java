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
    void loadFromDotAgentIncludesAgentsMdAsBehaviorRules() throws Exception {
        Path dotAgent = tempDir.resolve(".agent");
        Files.createDirectories(dotAgent);
        Files.writeString(dotAgent.resolve("IDENTITY.md"), "随访助手");
        Files.writeString(dotAgent.resolve("SOUL.md"), "耐心细致");
        Files.writeString(dotAgent.resolve("AGENTS.md"), "禁止编造检验结果");
        Files.writeString(dotAgent.resolve("USER.md"), "面向患者");

        String prompt = AvatarPromptComposer.loadFromDotAgent(dotAgent);

        assertThat(prompt).contains("## 身份设定").contains("随访助手");
        assertThat(prompt).contains("## 用户画像").contains("面向患者");
        assertThat(prompt).contains("## 人格与表达方式").contains("耐心细致");
        assertThat(prompt).contains("## 行为规则").contains("禁止编造检验结果");
        assertThat(prompt.indexOf("## 身份设定")).isLessThan(prompt.indexOf("## 用户画像"));
        assertThat(prompt.indexOf("## 用户画像")).isLessThan(prompt.indexOf("## 人格与表达方式"));
        assertThat(prompt.indexOf("## 人格与表达方式")).isLessThan(prompt.indexOf("## 行为规则"));
    }

    @Test
    void composeSkipsEmptyAgentsMd() throws Exception {
        Path dotAgent = tempDir.resolve(".agent");
        Files.createDirectories(dotAgent);
        Files.writeString(dotAgent.resolve("IDENTITY.md"), "identity");
        Files.writeString(dotAgent.resolve("SOUL.md"), "soul");
        Files.writeString(dotAgent.resolve("USER.md"), "user");

        String prompt = AvatarPromptComposer.loadFromDotAgent(dotAgent);

        assertThat(prompt).doesNotContain("## 行为规则");
        assertThat(prompt).contains("## 人格与表达方式").contains("soul");
    }
}
