package com.winning.ihs.agentrt.autoconfigure;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.JarFile;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * 打包产物静态校验（需先 {@code mvn -P!dev package}）。
 */
class JarPackagingVerificationTest {

    @Test
    void releaseJarsUseEnvironmentPostProcessorNotEmbeddedApplicationProperties() throws Exception {
        Path target = Path.of("target");
        assumeTrue(Files.isDirectory(target), "跳过：需先 mvn -P!dev package");

        Path thin = findJar(target, false);
        Path exec = findJar(target, true);
        assumeTrue(thin != null && exec != null, "跳过：未找到 thin/exec jar");

        assertReleaseJarLayout(thin, false);
        assertReleaseJarLayout(exec, true);
        assertNoYamlConfig(thin);
        assertNoYamlConfig(exec);
        assertNoDevProfiles(thin);
        assertNoDevProfiles(exec);
    }

    @Test
    void thinJarRegistersAutoConfigurationAndEnvironmentPostProcessor() throws Exception {
        Path thin = findJar(Path.of("target"), false);
        assumeTrue(thin != null, "跳过：需先 mvn -P!dev package");

        try (JarFile jar = new JarFile(thin.toFile())) {
            assertThat(jar.getEntry("META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports"))
                    .isNotNull();
            assertThat(jar.getEntry("META-INF/spring/org.springframework.boot.env.EnvironmentPostProcessor"))
                    .isNotNull();
            String eps = readEntry(jar, "META-INF/spring/org.springframework.boot.env.EnvironmentPostProcessor");
            assertThat(eps).contains("AgentRTConfigEnvironmentPostProcessor");
            assertThat(eps).contains("AgentRTSpringAiEnvironmentPostProcessor");
        }
    }

    private static void assertReleaseJarLayout(Path jarPath, boolean exec) throws Exception {
        try (JarFile jar = new JarFile(jarPath.toFile())) {
            String prefix = exec ? "BOOT-INF/classes/" : "";
            assertThat(jar.getEntry(prefix + "application.properties")).isNull();

            assertThat(jar.getEntry(prefix + "agentrt/agentrt-default.properties")).isNotNull();
            assertThat(readEntry(jar, prefix + "agentrt/agentrt-default.properties"))
                    .contains("agentrt.provider.wxp-dashscope.options.apiKey");
            assertThat(jar.getEntry(prefix + "agentrt/agentrt-standalone.properties")).isNotNull();
            assertThat(readEntry(jar, prefix + "agentrt/agentrt-standalone.properties")).contains("server.port=5700");
            assertThat(jar.getEntry(prefix + "agentrt/agentrt-embedded.properties")).isNotNull();
        }
    }

    private static void assertNoDevProfiles(Path jarPath) throws Exception {
        try (JarFile jar = new JarFile(jarPath.toFile())) {
            List<String> devProfiles = jar.stream()
                    .map(j -> j.getName())
                    .filter(name -> name.contains("application-lxl")
                            || name.contains("application-local")
                            || name.contains("application-tianchw"))
                    .toList();
            assertThat(devProfiles).isEmpty();
        }
    }

    private static void assertNoYamlConfig(Path jarPath) throws Exception {
        try (JarFile jar = new JarFile(jarPath.toFile())) {
            List<String> yamlEntries = jar.stream()
                    .map(j -> j.getName())
                    .filter(name -> name.endsWith(".yml") || name.endsWith(".yaml"))
                    .filter(name -> name.contains("application") || name.contains("agentrt-default"))
                    .toList();
            assertThat(yamlEntries).isEmpty();
        }
    }

    private static Path findJar(Path target, boolean exec) throws Exception {
        try (Stream<Path> stream = Files.list(target)) {
            return stream
                    .filter(p -> p.toString().endsWith(".jar"))
                    .filter(p -> {
                        String name = p.getFileName().toString();
                        return exec ? name.endsWith("-exec.jar") : name.matches("agentrt-.*\\.jar") && !name.contains("-exec");
                    })
                    .findFirst()
                    .orElse(null);
        }
    }

    private static String readEntry(JarFile jar, String name) throws Exception {
        try (var in = jar.getInputStream(jar.getEntry(name))) {
            return new String(in.readAllBytes());
        }
    }
}
