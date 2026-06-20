package com.winning.ihs.agentrt.asset.bundle;

import com.winning.ihs.agentrt.asset.bundle.RuntimeAssetsLoader;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.dgspace.DgspaceService;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.McpConfig;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import com.winning.ihs.agentrt.core.mcpsdk.McpRuntimeRegistry;
import com.winning.ihs.agentrt.core.memory.MemoryWorkspaceScope;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class RuntimeAssetsLoaderMcpConnectTest {

    @TempDir
    Path tempDir;

    private HashMap<String, McpConfig> originalMcp;
    private String originalRepoRoot;
        private McpClientService mcpService;

    @BeforeEach
    void setUp() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        originalMcp = new HashMap<>(props.getMcp());
        originalRepoRoot = props.getDgSpace().getRepoRoot();
        props.getMcp().clear();
        props.getDgSpace().setRepoRoot(tempDir.resolve("dspace").toString());
        props.getDgSpace().getSystem().setUrl(null);
        props.getDgSpace().getAgents().setUrl("file:///agents");
        McpRuntimeRegistry.clearFingerprintsForTest();
                mcpService = new McpClientService();
    }

    @AfterEach
    void tearDown() {
        RequestCtx.clear();
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.getDgSpace().setRepoRoot(originalRepoRoot);
        props.getMcp().clear();
        props.getMcp().putAll(originalMcp);
        McpClientService.INSTANCE = null;
        McpRuntimeRegistry.clearFingerprintsForTest();
        RuntimeAssetsLoader.invalidateAll();
    }

    @Test
    void ensureScopeMcpsConnectedAppliesDgSpaceOverApplication() throws Exception {
        Path dotAgent = tempDir.resolve("dspace/agents/mdtms/.agent/mcp");
        Files.createDirectories(dotAgent);
        Files.writeString(dotAgent.resolve("mcp.yaml"), """
                mcp:
                  mdt-clinical:
                    type: remote
                    url: http://127.0.0.1:8091/mcp
                    enabled: true
                """);

        McpConfig app = new McpConfig();
        app.setType("remote");
        app.setUrl("http://127.0.0.1:9000/mcp");
        app.setEnabled(true);
        AgentRTProp.INSTANCE.getMcp().put("mdt-clinical", app);

        Files.createDirectories(tempDir.resolve("dspace/agents/mdtms"));
        RequestCtx.setCurrent("s1", "u1", null);

        AgentInfo agent = AgentInfo.builder()
                .name("mdtms")
                .options(Map.of(MemoryWorkspaceScope.OPTION_DGSPACE_AGENT_ID, "mdtms"))
                .build();
        DgspaceService.bindForAgent(agent);

        RuntimeAssetsLoader.ensureScopeMcpsConnected();

        assertThat(AgentRTProp.INSTANCE.getMcp().get("mdt-clinical").getUrl())
                .isEqualTo("http://127.0.0.1:8091/mcp");
    }
}
