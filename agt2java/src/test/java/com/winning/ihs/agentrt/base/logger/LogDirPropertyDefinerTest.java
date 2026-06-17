package com.winning.ihs.agentrt.base.logger;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.storage.RunDirResolver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class LogDirPropertyDefinerTest {

    @TempDir
    Path tempDir;

    @Test
    void resolvesLogDirFromConfiguredRootDir() {
        String saved = AgentRTProp.INSTANCE.getRootDir();
        try {
            AgentRTProp.INSTANCE.setRootDir(tempDir.toString());
            String logDir = new LogDirPropertyDefiner().getPropertyValue();
            assertThat(logDir).isEqualTo(RunDirResolver.resolveLogDir(AgentRTProp.INSTANCE).toString());
            assertThat(logDir).endsWith("/logs");
        } finally {
            AgentRTProp.INSTANCE.setRootDir(saved);
        }
    }

    @Test
    void localProfileResolvesLogDirFromDefaultRootDir() {
        String saved = AgentRTProp.INSTANCE.getRootDir();
        try {
            AgentRTProp.INSTANCE.setRootDir(".run");
            Path logDir = RunDirResolver.resolveLogDir(AgentRTProp.INSTANCE);
            assertThat(logDir.toString()).endsWith("/.run/logs");
        } finally {
            AgentRTProp.INSTANCE.setRootDir(saved);
        }
    }
}
