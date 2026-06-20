package com.winning.ihs.agentrt.core.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class RunDirResolverTest {

    @TempDir
    Path tempDir;

    @Test
    void relativeDotRunAnchorsToAgentRtRunRoot() {
        Path runRoot = tempDir.resolve("repo-run");
        Path resolved = RunDirResolver.resolveToAbsolute(".run", runRoot.toString(), null);
        assertThat(resolved).isEqualTo(runRoot.toAbsolutePath().normalize());
    }

    @Test
    void relativeCustomRunStillUsesUserDirWhenNoConfigAnchor() {
        Path resolved = RunDirResolver.resolveToAbsolute(".custom-run", tempDir.resolve("ignored").toString(), null);
        assertThat(resolved.isAbsolute()).isTrue();
        assertThat(resolved.toString()).endsWith(".custom-run");
    }

    @Test
    void relativeDotRunFallsBackToConfigAnchorWhenRunRootUnset() {
        Path configDir = tempDir.resolve("config-home");
        Path resolved = RunDirResolver.resolveToAbsolute(".run", null, configDir.toString());
        assertThat(resolved).isEqualTo(configDir.resolve(".run").toAbsolutePath().normalize());
    }

    @Test
    void relativeDotRunAnchorsToMonorepoDevctlWhenRunRootUnset() throws IOException {
        Path monorepo = tempDir.resolve("monorepo");
        Path agentrt = monorepo.resolve("agentrt");
        Path agt2java = agentrt.resolve("agt2java");
        Files.createDirectories(agt2java);
        Files.writeString(monorepo.resolve("devctl.sh"), "# devctl");
        Files.writeString(agt2java.resolve("pom.xml"), "<project/>");

        Path wrongRun = agt2java.resolve(".run");
        Files.createDirectories(wrongRun);

        Path resolved = withUserDir(agt2java, () ->
                RunDirResolver.resolveToAbsolute(".run", null, null));
        assertThat(resolved).isEqualTo(monorepo.resolve(".run").toAbsolutePath().normalize());
        assertThat(resolved).isNotEqualTo(wrongRun.toAbsolutePath().normalize());
    }

    @Test
    void relativeDotRunAnchorsToParentWhenAgentrtSubmoduleDevctl() throws IOException {
        Path parent = tempDir.resolve("workspace");
        Path agentrt = parent.resolve("agentrt");
        Path agt2java = agentrt.resolve("agt2java");
        Files.createDirectories(agt2java);
        Files.writeString(agentrt.resolve("devctl.sh"), "# devctl");
        Files.writeString(agt2java.resolve("pom.xml"), "<project/>");

        Path resolved = withUserDir(agt2java, () ->
                RunDirResolver.resolveToAbsolute(".run", null, null));
        assertThat(resolved).isEqualTo(parent.resolve(".run").toAbsolutePath().normalize());
    }

    private static Path withUserDir(Path userDir, java.util.concurrent.Callable<Path> action) {
        String original = System.getProperty("user.dir");
        System.setProperty("user.dir", userDir.toAbsolutePath().normalize().toString());
        try {
            return action.call();
        } catch (Exception e) {
            throw new RuntimeException(e);
        } finally {
            System.setProperty("user.dir", original);
        }
    }
}
