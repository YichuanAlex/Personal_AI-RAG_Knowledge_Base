package com.winning.ihs.agentrt.core.digitalspace;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AvatarSpaceScannerTest {

    @TempDir
    Path tempDir;

    @Test
    void scansAvatarDirsUnderUserRepo() throws IOException {
        Path userRepo = tempDir.resolve("users/zhangsan");
        Path avatarDir = userRepo.resolve("fensh1");
        Files.createDirectories(avatarDir.resolve(".agent"));
        Files.writeString(avatarDir.resolve(".agent/fensh1.md"), """
            ---
            display_name: 分身1
            ---
            """);

        List<AvatarSpaceScanner.Entry> entries = AvatarSpaceScanner.scan(userRepo);
        assertThat(entries).hasSize(1);
        assertThat(entries.get(0).avatarDir()).isEqualTo("fensh1");
        assertThat(entries.get(0).configFile()).isEqualTo(avatarDir.resolve(".agent/fensh1.md"));
        assertThat(entries.get(0).legacy()).isFalse();
    }

    @Test
    void fallsBackToLegacyInstanceAvatarYaml() throws IOException {
        Path userRepo = tempDir.resolve("users/lisi");
        Path instanceDir = userRepo.resolve("instance/legacy1");
        Files.createDirectories(instanceDir);
        Files.writeString(instanceDir.resolve("avatar.yaml"), """
            display_name: 旧分身
            """);

        List<AvatarSpaceScanner.Entry> entries = AvatarSpaceScanner.scan(userRepo);
        assertThat(entries).isEmpty();
    }

    @Test
    void legacyYamlWhenTopLevelDirExistsWithoutDotAgent() throws IOException {
        Path userRepo = tempDir.resolve("users/wangwu");
        Path avatarDir = userRepo.resolve("avatar_old");
        Files.createDirectories(avatarDir);
        Path legacyYaml = userRepo.resolve("instance/avatar_old/avatar.yaml");
        Files.createDirectories(legacyYaml.getParent());
        Files.writeString(legacyYaml, """
            display_name: 旧结构分身
            """);

        List<AvatarSpaceScanner.Entry> entries = AvatarSpaceScanner.scan(userRepo);
        assertThat(entries).hasSize(1);
        assertThat(entries.get(0).avatarDir()).isEqualTo("avatar_old");
        assertThat(entries.get(0).configFile()).isEqualTo(legacyYaml);
        assertThat(entries.get(0).legacy()).isTrue();
    }

    @Test
    void prefersDotAgentConfigOverLegacyYaml() throws IOException {
        Path userRepo = tempDir.resolve("users/zhao");
        Path avatarDir = userRepo.resolve("both");
        Files.createDirectories(avatarDir.resolve(".agent"));
        Files.writeString(avatarDir.resolve(".agent/both.md"), """
            ---
            display_name: 新格式
            ---
            """);
        Path legacyYaml = userRepo.resolve("instance/both/avatar.yaml");
        Files.createDirectories(legacyYaml.getParent());
        Files.writeString(legacyYaml, """
            display_name: 旧格式
            """);

        List<AvatarSpaceScanner.Entry> entries = AvatarSpaceScanner.scan(userRepo);
        assertThat(entries).hasSize(1);
        assertThat(entries.get(0).configFile()).isEqualTo(avatarDir.resolve(".agent/both.md"));
        assertThat(entries.get(0).legacy()).isFalse();
    }

    @Test
    void skipsHiddenAndResourceDirs() throws IOException {
        Path userRepo = tempDir.resolve("users/chen");
        Files.createDirectories(userRepo.resolve("skills"));
        Files.createDirectories(userRepo.resolve("resource"));
        Files.createDirectories(userRepo.resolve(".git"));
        Files.createDirectories(userRepo.resolve("instance"));

        assertThat(AvatarSpaceScanner.scan(userRepo)).isEmpty();
    }

    @Test
    void returnsEmptyWhenUserRepoMissing() throws IOException {
        Path userRepo = tempDir.resolve("missing");
        assertThat(AvatarSpaceScanner.scan(userRepo)).isEmpty();
    }
}
