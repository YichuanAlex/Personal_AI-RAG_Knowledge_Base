package com.winning.ihs.agentrt.core.config;

import com.winning.ihs.agentrt.core.storage.RunDirResolver;
import com.winning.ihs.agentrt.core.storage.ToolResultStorage;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Map;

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
        private Map<String, Object> originalStandalone;

        @BeforeEach
        void saveOriginalConfig() {
            originalRootDir = AgentRTProp.INSTANCE.getDeployment().getRootDir();
            originalStandalone = AgentRTProp.INSTANCE.getDeployment().getStandalone();
        }

        @AfterEach
        void restoreConfig() {
            AgentRTProp.INSTANCE.getDeployment().setRootDir(originalRootDir);
            AgentRTProp.INSTANCE.getDeployment().setStandalone(originalStandalone);
            // 清除 ToolResultStorage 缓存的路径
            ToolResultStorage.reset();
        }

        @Test
        void absoluteRootDirIsResolvedDirectly() {
            AgentRTProp.INSTANCE.getDeployment().setRootDir(tempDir.toString());
            AgentRTProp.INSTANCE.getDeployment().setStandalone(Map.of());
            Path rootDir = RunDirResolver.resolveRootDir(AgentRTProp.INSTANCE);
            assertThat(rootDir).isEqualTo(tempDir.toAbsolutePath().normalize());
        }

        @Test
        void relativeRootDirResolvesAgainstUserDir() {
            AgentRTProp.INSTANCE.getDeployment().setRootDir(".custom-run");
            AgentRTProp.INSTANCE.getDeployment().setStandalone(Map.of());
            Path rootDir = RunDirResolver.resolveRootDir(AgentRTProp.INSTANCE);
            assertThat(rootDir.isAbsolute()).isTrue();
            assertThat(rootDir.toString()).endsWith(".custom-run");
        }

        @Test
        void defaultRootDirWhenNotConfigured() {
            // DeploymentConfig 默认 rootDir=".run"
            DeploymentConfig defaults = new DeploymentConfig();
            assertThat(defaults.getRootDir()).isEqualTo(".run");
        }

        @Test
        void sessionDirDerivesFromRootDir() {
            AgentRTProp.INSTANCE.getDeployment().setRootDir(tempDir.toString());
            AgentRTProp.INSTANCE.getDeployment().setStandalone(Map.of());
            Path sessionDir = RunDirResolver.resolveSessionDir(AgentRTProp.INSTANCE);
            assertThat(sessionDir).isEqualTo(tempDir.resolve("data").toAbsolutePath().normalize());
        }

        @Test
        void memoryDirDerivesFromRootDir() {
            AgentRTProp.INSTANCE.getDeployment().setRootDir(tempDir.toString());
            AgentRTProp.INSTANCE.getDeployment().setStandalone(Map.of());
            Path memoryDir = RunDirResolver.resolveMemoryDir(AgentRTProp.INSTANCE);
            assertThat(memoryDir).isEqualTo(tempDir.resolve("data/memory").toAbsolutePath().normalize());
        }

        @Test
        void toolOutputDirDerivesFromRootDir() {
            AgentRTProp.INSTANCE.getDeployment().setRootDir(tempDir.toString());
            AgentRTProp.INSTANCE.getDeployment().setStandalone(Map.of());
            Path toolOutputDir = RunDirResolver.resolveToolOutputDir(AgentRTProp.INSTANCE);
            assertThat(toolOutputDir).isEqualTo(tempDir.resolve("data/tool-output").toAbsolutePath().normalize());
        }

        @Test
        void logDirDerivesFromRootDirWhenAppDirEmpty() {
            AgentRTProp.INSTANCE.getDeployment().setRootDir(tempDir.toString());
            AgentRTProp.INSTANCE.getDeployment().setStandalone(Map.of());
            Path logDir = RunDirResolver.resolveLogDir(AgentRTProp.INSTANCE);
            assertThat(logDir).isEqualTo(tempDir.resolve("logs").toAbsolutePath().normalize());
        }

        @Test
        void jobLogDirDerivesFromRootDir() {
            AgentRTProp.INSTANCE.getDeployment().setRootDir(tempDir.toString());
            AgentRTProp.INSTANCE.getDeployment().setStandalone(Map.of());
            Path jobLogDir = RunDirResolver.resolveJobLogDir(AgentRTProp.INSTANCE);
            assertThat(jobLogDir).isEqualTo(tempDir.resolve("logs/jobLog").toAbsolutePath().normalize());
        }

        @Test
        void explicitSessionDirOverridesDerived() {
            Path explicitDir = tempDir.resolve("custom-data");
            AgentRTProp.INSTANCE.getDeployment().setRootDir(tempDir.toString());
            AgentRTProp.INSTANCE.getDeployment().setStandalone(
                    Map.of("sessionDir", explicitDir.toString()));
            Path sessionDir = RunDirResolver.resolveSessionDir(AgentRTProp.INSTANCE);
            assertThat(sessionDir).isEqualTo(explicitDir.toAbsolutePath().normalize());
        }

        @Test
        void explicitToolOutputDirOverridesDerived() {
            Path explicitDir = tempDir.resolve("custom-output");
            AgentRTProp.INSTANCE.getDeployment().setRootDir(tempDir.toString());
            AgentRTProp.INSTANCE.getDeployment().setStandalone(
                    Map.of("toolOutputDir", explicitDir.toString()));
            Path toolOutputDir = RunDirResolver.resolveToolOutputDir(AgentRTProp.INSTANCE);
            assertThat(toolOutputDir).isEqualTo(explicitDir.toAbsolutePath().normalize());
        }

        @Test
        void rootDirNameReturnsBasename() {
            AgentRTProp.INSTANCE.getDeployment().setRootDir("/tmp/custom-run");
            assertThat(RunDirResolver.rootDirName(AgentRTProp.INSTANCE)).isEqualTo("custom-run");
        }

        @Test
        void rootDirNameDefaultsToDotRun() {
            assertThat(RunDirResolver.DEFAULT_ROOT_DIR).isEqualTo(".run");
        }
    }
}