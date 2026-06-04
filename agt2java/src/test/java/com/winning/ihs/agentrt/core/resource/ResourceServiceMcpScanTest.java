package com.winning.ihs.agentrt.core.resource;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.McpConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;

import static org.assertj.core.api.Assertions.assertThat;

class ResourceServiceMcpScanTest {

    @TempDir
    Path tempDir;

    private String originalRepoRoot;
    private String originalSystemUrl;
    private HashMap<String, McpConfig> originalMcp;

    @BeforeEach
    void saveConfig() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        originalRepoRoot = props.getDigitalSpace().getRepoRoot();
        originalSystemUrl = props.getDigitalSpace().getSystem().getUrl();
        originalMcp = new HashMap<>(props.getMcp());
        props.getDigitalSpace().getSystem().setUrl(null);
        props.getDigitalSpace().getAgents().setUrl(null);
        props.getDigitalSpace().getDoppel().setBaseUrl(null);
    }

    @AfterEach
    void restoreConfig() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.getDigitalSpace().setRepoRoot(originalRepoRoot);
        props.getDigitalSpace().getSystem().setUrl(originalSystemUrl);
        props.getMcp().clear();
        props.getMcp().putAll(originalMcp);
    }

    @Test
    void scanAllFindsMcpUnderRepoRootWhenResourceDirExists() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(tempDir.toString());
        props.getDigitalSpace().setRepoRoot("dspace");
        props.getDigitalSpace().getDoppel().setLocal("doppel");

        Path system = tempDir.resolve("dspace/system");
        Files.createDirectories(system.resolve("resource/skills"));
        Path mcpDir = system.resolve("mcp/mdt-clinical");
        Files.createDirectories(mcpDir);
        Files.writeString(mcpDir.resolve("connection.yaml"), """
                type: remote
                url: http://127.0.0.1:8091/mcp
                enabled: true
                """);

        ResourceService service = new ResourceService();
        service.scanAll();
        service.registerNewMcps(props);

        assertThat(props.getMcp()).containsKey("mdt-clinical");
        assertThat(props.getMcp().get("mdt-clinical").getUrl()).isEqualTo("http://127.0.0.1:8091/mcp");
    }

    @Test
    void scanAllFindsMcpCatalogUnderResourceMcp() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(tempDir.toString());
        props.getDigitalSpace().setRepoRoot("dspace");
        props.getDigitalSpace().getDoppel().setLocal("doppel");

        Path mcpRoot = tempDir.resolve("dspace/system/resource/mcp");
        Files.createDirectories(mcpRoot);
        Files.writeString(mcpRoot.resolve("mcp.yaml"), """
                mcp:
                  consultation:
                    type: remote
                    url: http://127.0.0.1:9000/mcp
                    enabled: true
                """);

        ResourceService service = new ResourceService();
        service.scanAll();
        service.registerNewMcps(props);

        assertThat(props.getMcp()).containsKey("consultation");
        assertThat(props.getMcp().get("consultation").getUrl()).isEqualTo("http://127.0.0.1:9000/mcp");
    }
}
