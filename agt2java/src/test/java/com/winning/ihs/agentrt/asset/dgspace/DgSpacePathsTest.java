package com.winning.ihs.agentrt.asset.dgspace;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class DgSpacePathsTest {

    @TempDir
    Path tempDir;

    @Test
    void agentConfigFileResolvesDotAgentMd() {
        Path agentsRoot = Path.of("/data/repos/agents");
        Path configFile = DgSpacePaths.agentConfigFile(agentsRoot, "agent_mdt");
        assertThat(configFile).isEqualTo(
                Path.of("/data/repos/agents/agent_mdt/.agent/agent_mdt.md"));
    }

    @Test
    void doppelUserRepoUsesBareUserCode() {
        Path doppelRepo = DgSpacePaths.doppelUserRepo(Path.of("/data/repos/doppel"), "zhangsan");
        assertThat(doppelRepo).isEqualTo(Path.of("/data/repos/doppel/zhangsan"));
    }

    @Test
    void avatarManifestUnderPersonDir() {
        Path manifest = DgSpacePaths.avatarManifestFile(
                Path.of("/data/doppel/admin"), "emrwrt");
        assertThat(manifest).isEqualTo(
                Path.of("/data/doppel/admin/emrwrt/.agent/person/manifest.yaml"));
    }

    @Test
    void userSharedDirPointsToSharedSubdir() {
        Path userRepo = tempDir.resolve("doppel/admin");
        assertThat(DgSpacePaths.userSharedDir(userRepo))
                .isEqualTo(userRepo.resolve("shared"));
    }

    @Test
    void nestedSharedDirReturnsNullWhenMissing() {
        assertThat(DgSpacePaths.nestedSharedDir(tempDir.resolve("doppel/legacy"))).isNull();
    }

    @Test
    void isHiddenOrSharedDir() {
        assertThat(DgSpacePaths.isHiddenOrSharedDir("skills")).isTrue();
        assertThat(DgSpacePaths.isHiddenOrSharedDir(".agent")).isTrue();
        assertThat(DgSpacePaths.isHiddenOrSharedDir("shared")).isTrue();
        assertThat(DgSpacePaths.isHiddenOrSharedDir("normal-dir")).isFalse();
    }
}
