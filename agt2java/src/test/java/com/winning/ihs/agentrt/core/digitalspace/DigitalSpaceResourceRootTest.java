package com.winning.ihs.agentrt.core.digitalspace;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.resource.ResourceScanner;
import com.winning.ihs.agentrt.core.resource.ResourceType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class DigitalSpaceResourceRootTest {

    @TempDir
    Path tempDir;

    @Test
    void resolveResourceRootPrefersResourceSubdir() throws IOException {
        Path userRepo = tempDir.resolve("users/tester_user");
        Files.createDirectories(userRepo.resolve("resource/skills/s1"));
        Files.writeString(userRepo.resolve("resource/skills/s1/SKILL.md"), "---\nname: s1\n---\n");

        Path resourceRoot = DigitalSpacePathResolver.resolveResourceRoot(userRepo);
        assertThat(resourceRoot).isEqualTo(userRepo.resolve("resource"));

        ResourceScanner scanner = new ResourceScanner();
        var entries = scanner.scanSkillRoots(resourceRoot.resolve(ResourceType.SKILL.dirName()), "user-t", 1);
        assertThat(entries).hasSize(1);
        assertThat(entries.get(0).getName()).isEqualTo("s1");
    }

    @Test
    void resolveResourceRootFallsBackToRepoRoot() {
        Path userRepo = tempDir.resolve("users/legacy");
        assertThat(DigitalSpacePathResolver.resolveResourceRoot(userRepo)).isEqualTo(userRepo);
    }

    @Test
    void avatarScannerSkipsResourceDir() throws IOException {
        Path userRepo = tempDir.resolve("users/tester_user");
        Files.createDirectories(userRepo.resolve("resource/skills"));
        Files.createDirectories(userRepo.resolve("avatar-1/.agent/person"));
        Files.writeString(userRepo.resolve("avatar-1/.agent/person/manifest.yaml"), """
            instance_id: "1"
            display_name: 测试分身
            """);

        assertThat(AvatarSpaceScanner.scan(userRepo)).hasSize(1);
    }
}
