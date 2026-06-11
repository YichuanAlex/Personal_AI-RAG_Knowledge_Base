package com.winning.ihs.agentrt.core.bundle;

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

class McpDgSpaceBootstrapTest {

    @TempDir
    Path tempDir;

    private HashMap<String, McpConfig> originalMcp;
    private String originalRepoRoot;

    @BeforeEach
    void setUp() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        originalMcp = new HashMap<>(props.getMcp());
        originalRepoRoot = props.getDgSpace().getRepoRoot();
        props.getMcp().clear();
        props.getDgSpace().setRepoRoot(tempDir.resolve("dspace").toString());
        props.getDgSpace().getSystem().setUrl(null);
        props.getDgSpace().getAgents().setUrl("file:///agents");
    }

    @AfterEach
    void tearDown() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.getDgSpace().setRepoRoot(originalRepoRoot);
        props.getMcp().clear();
        props.getMcp().putAll(originalMcp);
    }

    @Test
    void registerAllFromDgSpaceAtStartupOverridesApplication() throws Exception {
        McpConfig app = new McpConfig();
        app.setType("remote");
        app.setUrl("http://127.0.0.1:9000/mcp");
        app.setEnabled(true);
        AgentRTProp.INSTANCE.getMcp().put("mdt-clinical", app);

        Path mcpRoot = tempDir.resolve("dspace/agents/mdtms/.agent/mcp");
        Files.createDirectories(mcpRoot);
        Files.writeString(mcpRoot.resolve("mcp.yaml"), """
                mcp:
                  mdt-clinical:
                    type: remote
                    url: http://127.0.0.1:8091/mcp
                    enabled: true
                """);

        int count = McpDgSpaceBootstrap.registerAllFromDgSpace();

        assertThat(count).isEqualTo(1);
        assertThat(AgentRTProp.INSTANCE.getMcp().get("mdt-clinical").getUrl())
                .isEqualTo("http://127.0.0.1:8091/mcp");
    }

    @Test
    void registerAllIncludesOnlyDgSpaceNotPlatformDuplicate() throws Exception {
        McpConfig app = new McpConfig();
        app.setType("remote");
        app.setUrl("http://127.0.0.1:9000/mcp");
        app.setEnabled(true);
        AgentRTProp.INSTANCE.getMcp().put("only-app", app);

        int count = McpDgSpaceBootstrap.registerAllFromDgSpace();

        assertThat(count).isZero();
        assertThat(AgentRTProp.INSTANCE.getMcp().get("only-app").getUrl())
                .isEqualTo("http://127.0.0.1:9000/mcp");
    }
}
