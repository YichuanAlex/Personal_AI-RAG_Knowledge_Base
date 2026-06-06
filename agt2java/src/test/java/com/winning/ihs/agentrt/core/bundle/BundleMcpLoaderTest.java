package com.winning.ihs.agentrt.core.bundle;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class BundleMcpLoaderTest {

    @TempDir
    Path tempDir;

    @Test
    void parsesConnectionYaml() throws Exception {
        Path mcpDir = tempDir.resolve("mdt-clinical");
        Files.createDirectories(mcpDir);
        Files.writeString(mcpDir.resolve("connection.yaml"), """
                type: remote
                url: http://127.0.0.1:8091/mcp
                enabled: true
                """);

        List<BundleMcpLoader.McpResource> resources =
                BundleMcpLoader.scanMcpDir(tempDir, "system", 0);

        assertThat(resources).hasSize(1);
        assertThat(resources.get(0).name()).isEqualTo("mdt-clinical");
        assertThat(resources.get(0).config().getUrl()).isEqualTo("http://127.0.0.1:8091/mcp");
    }
}
