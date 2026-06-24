package com.winning.ihs.agentrt.asset.avatar;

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
    void scansAgentMdUnderDotAgent() throws IOException {
        Path userRepo = tempDir.resolve("doppel/admin");
        Path avatarDir = userRepo.resolve("emrwrt");
        Files.createDirectories(avatarDir.resolve(".agent/person"));
        Files.writeString(avatarDir.resolve(".agent/agent.md"), """
            ---
            instance_id: emrwrt
            display_name: 病历书写
            ---
            """);

        List<AvatarSpaceEntry> entries = AvatarSpaceScanner.scan(userRepo);
        assertThat(entries).hasSize(1);
        assertThat(entries.get(0).avatarDir()).isEqualTo("emrwrt");
        assertThat(entries.get(0).configFile()).isEqualTo(avatarDir.resolve(".agent/agent.md"));
    }

    @Test
    void skipsDirsWithoutAgentMd() throws IOException {
        Path userRepo = tempDir.resolve("doppel/admin");
        Files.createDirectories(userRepo.resolve("empty/.agent/person"));
        Files.createDirectories(userRepo.resolve("skills"));
        Files.createDirectories(userRepo.resolve("shared"));

        assertThat(AvatarSpaceScanner.scan(userRepo)).isEmpty();
    }

    @Test
    void returnsEmptyWhenUserRepoMissing() throws IOException {
        assertThat(AvatarSpaceScanner.scan(tempDir.resolve("missing"))).isEmpty();
    }
}
