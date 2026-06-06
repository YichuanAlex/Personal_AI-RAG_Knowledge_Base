package com.winning.ihs.agentrt.core.dgspace;

import com.winning.ihs.agentrt.core.bundle.BundleContentScanner;
import com.winning.ihs.agentrt.core.bundle.BundleAssetType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class DgSpaceBundleRefTest {

    @TempDir
    Path tempDir;

    @Test
    void userSharedDirPointsToSharedSubdir() throws IOException {
        Path userRepo = tempDir.resolve("doppel/admin");
        Files.createDirectories(userRepo.resolve("shared/skills/s1"));
        Files.writeString(userRepo.resolve("shared/skills/s1/SKILL.md"), "---\nname: s1\n---\n");

        Path sharedRoot = DgSpacePathResolver.userSharedDir(userRepo);
        assertThat(sharedRoot).isEqualTo(userRepo.resolve("shared"));

        BundleContentScanner scanner = new BundleContentScanner();
        var entries = scanner.scanSkillRoots(sharedRoot.resolve(BundleAssetType.SKILL.dirName()), "doppel-shared-admin", 1);
        assertThat(entries).hasSize(1);
        assertThat(entries.get(0).getName()).isEqualTo("s1");
    }

    @Test
    void nestedSharedDirReturnsNullWhenMissing() {
        Path userRepo = tempDir.resolve("doppel/legacy");
        assertThat(DgSpacePathResolver.nestedSharedDir(userRepo)).isNull();
    }

    @Test
    void avatarScannerSkipsSharedDir() throws IOException {
        Path userRepo = tempDir.resolve("doppel/admin");
        Files.createDirectories(userRepo.resolve("shared/skills"));
        Files.createDirectories(userRepo.resolve("emrwrt/.agent/person"));
        Files.writeString(userRepo.resolve("emrwrt/.agent/person/manifest.yaml"), """
            instance_id: "1"
            display_name: 测试分身
            """);

        assertThat(AvatarSpaceScanner.scan(userRepo)).hasSize(1);
    }
}
