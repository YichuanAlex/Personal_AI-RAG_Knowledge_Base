package com.winning.ihs.agentrt.core.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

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
}
