package com.winning.ihs.agentrt.core.dgspace;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class DgSpacePathResolverTest {

    @TempDir
    Path tempDir;

    @Test
    void agentConfigFileResolvesDotAgentMd() {
        Path agentsRoot = Path.of("/data/repos/agents");
        Path configFile = DgSpacePathResolver.agentConfigFile(agentsRoot, "agent_mdt");
        assertThat(configFile).isEqualTo(
                Path.of("/data/repos/agents/agent_mdt/.agent/agent_mdt.md"));
    }

    @Test
    void doppelUserRepoUsesBareUserCode() {
        Path doppelRepo = DgSpacePathResolver.doppelUserRepo(Path.of("/data/repos/doppel"), "zhangsan");
        assertThat(doppelRepo).isEqualTo(Path.of("/data/repos/doppel/zhangsan"));
    }

    @Test
    void avatarManifestUnderPersonDir() {
        Path manifest = DgSpacePathResolver.avatarManifestFile(
                Path.of("/data/doppel/admin"), "emrwrt");
        assertThat(manifest).isEqualTo(
                Path.of("/data/doppel/admin/emrwrt/.agent/person/manifest.yaml"));
    }

    @Test
    void isHiddenOrSharedDir() {
        assertThat(DgSpacePathResolver.isHiddenOrSharedDir("skills")).isTrue();
        assertThat(DgSpacePathResolver.isHiddenOrSharedDir(".agent")).isTrue();
        assertThat(DgSpacePathResolver.isHiddenOrSharedDir("shared")).isTrue();
        assertThat(DgSpacePathResolver.isHiddenOrSharedDir("normal-dir")).isFalse();
    }
}
