package com.winning.ihs.agentrt.core.bundle;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class BundleMcpCatalogTest {

    @TempDir
    Path tempDir;

    @Test
    void emptyCatalogReturnsNoResources() throws Exception {
        Path mcpRoot = tempDir.resolve("mcp");
        Files.createDirectories(mcpRoot);
        Files.writeString(mcpRoot.resolve("mcp.yaml"), "mcp: {}\n");

        List<BundleMcpLoader.McpResource> resources =
                BundleMcpLoader.scanUserMcpRoot(mcpRoot, "user-u", 1);
        assertThat(resources).isEmpty();
    }

    @Test
    void catalogRegistersMcpServers() throws Exception {
        Path mcpRoot = tempDir.resolve("mcp");
        Files.createDirectories(mcpRoot);
        Files.writeString(mcpRoot.resolve("mcp.yaml"), """
            mcp:
              my-mcp:
                type: remote
                url: http://127.0.0.1:9000/mcp
                enabled: true
            """);

        List<BundleMcpLoader.McpResource> resources =
                BundleMcpLoader.scanUserMcpRoot(mcpRoot, "user-u", 1);
        assertThat(resources).hasSize(1);
        assertThat(resources.get(0).name()).isEqualTo("my-mcp");
        assertThat(resources.get(0).config().getUrl()).contains("9000");
    }
}
