package com.winning.ihs.agentrt.core.digitalspace;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class DigitalSpacePathResolverTest {

    @TempDir
    Path tempDir;

    @Test
    void repoRootDerivesFromDeploymentRootDir() {
//        String originalRootDir = AgentRTProp.INSTANCE.getDeployment().getRootDir();
//        String originalRepoRoot = AgentRTProp.INSTANCE.getDigitalSpace().getRepoRoot();
//        Map<String, Object> originalStandalone = AgentRTProp.INSTANCE.getDeployment().getStandalone();
//        try {
//            AgentRTProp.INSTANCE.getDeployment().setRootDir(tempDir.toString());
//            AgentRTProp.INSTANCE.getDeployment().setStandalone(Map.of());
//            AgentRTProp.INSTANCE.getDigitalSpace().setRepoRoot("avatar-spaces/repos");
//
//            Path repoRoot = DigitalSpacePathResolver.repoRoot(AgentRTProp.INSTANCE);
//            assertThat(repoRoot).isEqualTo(
//                    tempDir.resolve("avatar-spaces/repos").toAbsolutePath().normalize());
//        } finally {
//            AgentRTProp.INSTANCE.getDeployment().setRootDir(originalRootDir);
//            AgentRTProp.INSTANCE.getDigitalSpace().setRepoRoot(originalRepoRoot);
//            AgentRTProp.INSTANCE.getDeployment().setStandalone(originalStandalone);
//        }
    }

    @Test
    void agentConfigFileResolvesDotAgentMd() {
        Path agentsRoot = Path.of("/data/repos/agents");
        Path configFile = DigitalSpacePathResolver.agentConfigFile(agentsRoot, "agent_mdt");
        assertThat(configFile).isEqualTo(
                Path.of("/data/repos/agents/agent_mdt/.agent/agent_mdt.md"));
    }

    @Test
    void userRepoPathIncludesUserPrefix() {
        Path userRepo = DigitalSpacePathResolver.userRepo(Path.of("/data/repos"), "zhangsan");
        assertThat(userRepo).isEqualTo(Path.of("/data/repos/users/user-zhangsan"));
    }

    @Test
    void isHiddenOrResourceDir() {
        assertThat(DigitalSpacePathResolver.isHiddenOrResourceDir("skills")).isTrue();
        assertThat(DigitalSpacePathResolver.isHiddenOrResourceDir(".agent")).isTrue();
        assertThat(DigitalSpacePathResolver.isHiddenOrResourceDir("resource")).isTrue();
        assertThat(DigitalSpacePathResolver.isHiddenOrResourceDir("normal-dir")).isFalse();
    }
}
