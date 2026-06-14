package com.winning.ihs.agentrt.auto.configure;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * 验证 mvn package 产出 thin jar（主 artifact）与 exec jar（S3 可执行）。
 */
class DualArtifactBuildTest {

    @Test
    void thinJarAndExecJarBothExistAfterPackage() throws Exception {
        Path target = Path.of("target");
        if (!Files.isDirectory(target)) {
            return;
        }
        try (var stream = Files.list(target)) {
            var jars = stream
                    .filter(p -> p.toString().endsWith(".jar"))
                    .map(p -> p.getFileName().toString())
                    .toList();
            boolean hasExec = jars.stream().anyMatch(n -> n.matches("agentrt-.*-exec\\.jar"));
            assumeTrue(hasExec, "跳过：需先 mvn package 生成 exec jar");
            assertThat(jars).anyMatch(n -> n.matches("agentrt-.*\\.jar") && !n.contains("-exec"));
            assertThat(jars).anyMatch(n -> n.matches("agentrt-.*-exec\\.jar"));
        }
    }
}
