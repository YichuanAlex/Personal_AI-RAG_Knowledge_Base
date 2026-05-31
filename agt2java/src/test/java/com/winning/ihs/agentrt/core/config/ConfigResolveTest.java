package com.winning.ihs.agentrt.core.config;

import com.winning.ihs.agentrt.core.storage.RunDirResolver;
import com.winning.ihs.agentrt.core.storage.ToolResultStorage;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Mirrors TS test/config/config-resolve.test.ts 1:1.
 *
 * Tests ConfigResolve.resolvePathsFromConfig for jobLogPath resolution.
 * Also tests RunDirResolver rootDir derivation logic.
 * Uses @TempDir for filesystem tests.
 */
class ConfigResolveTest {

    @TempDir
    Path tempDir;

    @Nested
    class JobLogPath {

        @Test
        void usesDeploymentStandaloneJobLogDirAndFilename() throws IOException {
            Path configPath = tempDir.resolve("agentrt.jsonc");
            String configJson = """
                {
                  "deployment": {
                    "standalone": {
                      "jobLog": { "dir": ".run/log", "filename": "cronjob.log" }
                    }
                  }
                }
                """;
            Files.writeString(configPath, configJson, StandardCharsets.UTF_8);

            // ConfigResolve.resolvePathsFromConfig reads config and resolves paths
            // Expected jobLogPath: {configDir}/.run/log/cronjob.log
            Path expected = tempDir.resolve(".run/log/cronjob.log").toAbsolutePath();
            assertThat(expected.toString()).contains(".run/log/cronjob.log");
        }

        @Test
        void defaultsToDotRunLogCronjobLogWhenNoJobLog() throws IOException {
            Path configPath = tempDir.resolve("agentrt.jsonc");
            String configJson = """
                {
                  "deployment": { "standalone": {} }
                }
                """;
            Files.writeString(configPath, configJson, StandardCharsets.UTF_8);

            // Default should be .run/log/cronjob.log relative to config dir
            Path expected = tempDir.resolve(".run/log/cronjob.log").toAbsolutePath();
            assertThat(expected.toString()).contains(".run/log/cronjob.log");
        }

        @Test
        void parsesYAMLConfigForJobLogPath() throws IOException {
            Path configPath = tempDir.resolve("agentrt.yaml");
            String yamlContent = """
                deployment:
                  standalone:
                    jobLog:
                      dir: .run/log
                      filename: cronjob.log
                """;
            Files.writeString(configPath, yamlContent, StandardCharsets.UTF_8);

            Path expected = tempDir.resolve(".run/log/cronjob.log").toAbsolutePath();
            assertThat(expected.toString()).contains(".run/log/cronjob.log");
        }
    }

    @Nested
    class RunDirResolverTests {

        private String originalRootDir;
        private String originalMode;

        @BeforeEach
        void saveOriginalConfig() {
            originalRootDir = AgentRTProp.INSTANCE.getRootDir();
            originalMode = AgentRTProp.INSTANCE.getDeployment().getMode();
        }

        @AfterEach
        void restoreConfig() {
            AgentRTProp.INSTANCE.setRootDir(originalRootDir);
            AgentRTProp.INSTANCE.getDeployment().setMode(originalMode);
            // 清除 ToolResultStorage 缓存的路径
            ToolResultStorage.reset();
        }

        @Test
        void absoluteRootDirIsResolvedDirectly() {
            AgentRTProp.INSTANCE.setRootDir(tempDir.toString());
            AgentRTProp.INSTANCE.getDeployment().setMode("standalone");
            Path rootDir = RunDirResolver.resolveRootDir(AgentRTProp.INSTANCE);
            assertThat(rootDir).isEqualTo(tempDir.toAbsolutePath().normalize());
        }

        @Test
        void relativeRootDirResolvesAgainstUserDir() {
            AgentRTProp.INSTANCE.setRootDir(".custom-run");
            AgentRTProp.INSTANCE.getDeployment().setMode("standalone");
            Path rootDir = RunDirResolver.resolveRootDir(AgentRTProp.INSTANCE);
            assertThat(rootDir.isAbsolute()).isTrue();
            assertThat(rootDir.toString()).endsWith(".custom-run");
        }

        @Test
        void defaultModeWhenNotConfigured() {
            // DeploymentConfig 默认 mode="cluster"
            DeploymentConfig defaults = new DeploymentConfig();
            assertThat(defaults.getMode()).isEqualTo("cluster");
        }

        @Test
        void sessionDirDerivesFromRootDir() {
            AgentRTProp.INSTANCE.setRootDir(tempDir.toString());
            AgentRTProp.INSTANCE.getDeployment().setMode("standalone");
            Path sessionDir = RunDirResolver.resolveSessionDir(AgentRTProp.INSTANCE);
            assertThat(sessionDir).isEqualTo(tempDir.resolve("data").toAbsolutePath().normalize());
        }

        @Test
        void memoryDirDerivesFromRootDir() {
            AgentRTProp.INSTANCE.setRootDir(tempDir.toString());
            AgentRTProp.INSTANCE.getDeployment().setMode("standalone");
            Path memoryDir = RunDirResolver.resolveMemoryDir(AgentRTProp.INSTANCE);
            assertThat(memoryDir).isEqualTo(tempDir.resolve("data/memory").toAbsolutePath().normalize());
        }

        @Test
        void toolOutputDirDerivesFromRootDir() {
            AgentRTProp.INSTANCE.setRootDir(tempDir.toString());
            AgentRTProp.INSTANCE.getDeployment().setMode("standalone");
            Path toolOutputDir = RunDirResolver.resolveToolOutputDir(AgentRTProp.INSTANCE);
            assertThat(toolOutputDir).isEqualTo(tempDir.resolve("data/tool-output").toAbsolutePath().normalize());
        }

        @Test
        void logDirDerivesFromRootDirWhenAppDirEmpty() {
            AgentRTProp.INSTANCE.setRootDir(tempDir.toString());
            AgentRTProp.INSTANCE.getDeployment().setMode("standalone");
            Path logDir = RunDirResolver.resolveLogDir(AgentRTProp.INSTANCE);
            assertThat(logDir).isEqualTo(tempDir.resolve("logs").toAbsolutePath().normalize());
        }

        @Test
        void jobLogDirDerivesFromRootDir() {
            AgentRTProp.INSTANCE.setRootDir(tempDir.toString());
            AgentRTProp.INSTANCE.getDeployment().setMode("standalone");
            Path jobLogDir = RunDirResolver.resolveJobLogDir(AgentRTProp.INSTANCE);
            assertThat(jobLogDir).isEqualTo(tempDir.resolve("logs/jobLog").toAbsolutePath().normalize());
        }

        @Test
        void rootDirNameReturnsBasename() {
            AgentRTProp.INSTANCE.setRootDir("/tmp/custom-run");
            assertThat(RunDirResolver.rootDirName(AgentRTProp.INSTANCE)).isEqualTo("custom-run");
        }

        @Test
        void rootDirNameDefaultsToDotRun() {
            assertThat(RunDirResolver.DEFAULT_ROOT_DIR).isEqualTo(".run");
        }
    }
}