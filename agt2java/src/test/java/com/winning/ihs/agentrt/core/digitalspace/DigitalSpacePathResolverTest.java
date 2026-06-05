package com.winning.ihs.agentrt.core.digitalspace;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class DigitalSpacePathResolverTest {

    @TempDir
    Path tempDir;

    @Test
    void agentConfigFileResolvesDotAgentMd() {
        Path agentsRoot = Path.of("/data/repos/agents");
        Path configFile = DigitalSpacePathResolver.agentConfigFile(agentsRoot, "agent_mdt");
        assertThat(configFile).isEqualTo(
                Path.of("/data/repos/agents/agent_mdt/.agent/agent_mdt.md"));
    }

    @Test
    void doppelUserRepoUsesBareUserCode() {
        Path doppelRepo = DigitalSpacePathResolver.doppelUserRepo(Path.of("/data/repos/doppel"), "zhangsan");
        assertThat(doppelRepo).isEqualTo(Path.of("/data/repos/doppel/zhangsan"));
    }

    @Test
    void avatarManifestUnderPersonDir() {
        Path manifest = DigitalSpacePathResolver.avatarManifestFile(
                Path.of("/data/doppel/admin"), "emrwriter");
        assertThat(manifest).isEqualTo(
                Path.of("/data/doppel/admin/emrwriter/.agent/person/manifest.yaml"));
    }

    @Test
    void isHiddenOrResourceDir() {
        assertThat(DigitalSpacePathResolver.isHiddenOrResourceDir("skills")).isTrue();
        assertThat(DigitalSpacePathResolver.isHiddenOrResourceDir(".agent")).isTrue();
        assertThat(DigitalSpacePathResolver.isHiddenOrResourceDir("resource")).isTrue();
        assertThat(DigitalSpacePathResolver.isHiddenOrResourceDir("normal-dir")).isFalse();
    }
}
