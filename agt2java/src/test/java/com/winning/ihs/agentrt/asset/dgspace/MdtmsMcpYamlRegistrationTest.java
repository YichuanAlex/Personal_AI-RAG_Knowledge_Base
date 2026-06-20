package com.winning.ihs.agentrt.asset.dgspace;

import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.bundle.BundleRootResolver;
import com.winning.ihs.agentrt.asset.bundle.McpResource;
import com.winning.ihs.agentrt.asset.bundle.RuntimeAssetsLoader;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.McpConfig;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import com.winning.ihs.agentrt.core.mcpsdk.McpRuntimeRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 使用工作区真实 dgspace/agents/mdtms 验证 mcp.yaml 注册（8091 需在线）。
 */
@EnabledIf("com.winning.ihs.agentrt.asset.dgspace.DgspaceTestSupport#isRepoPresent")
class MdtmsMcpYamlRegistrationTest {

    private DgspaceTestSupport.Session session;
    private Map<String, McpConfig> originalMcp;

    @BeforeEach
    void setUp() {
        session = DgspaceTestSupport.open();
        originalMcp = new HashMap<>(AgentRTProp.INSTANCE.getMcp());
        RuntimeAssetsLoader.invalidateAll();
    }

    @AfterEach
    void tearDown() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.getMcp().clear();
        props.getMcp().putAll(originalMcp);
        McpClientService.INSTANCE = null;
        RuntimeAssetsLoader.invalidateAll();
        if (session != null) {
            session.close();
        }
    }

    @Test
    void registerFromRealMdtmsYaml() {
        AgentInfo agent = mdtmsAgent();
        applyMergedMcps(agent);
        assertThat(AgentRTProp.INSTANCE.getMcp().get("mdt-clinical")).isNotNull();
        assertThat(AgentRTProp.INSTANCE.getMcp().get("mdt-clinical").getUrl())
                .isEqualTo("http://127.0.0.1:8091/mcp");
    }

    static boolean mdtClinicalServerOnline() {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("127.0.0.1", 8091), 500);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    @Test
    @EnabledIf("mdtClinicalServerOnline")
    void connectRealMdtClinicalWhenServerOnline() {
        AgentInfo agent = mdtmsAgent();
        applyMergedMcps(agent);
        McpClientService service = new McpClientService();
        for (McpResource resource : RuntimeAssetsLoader.loadMergedFor(agent).mcps()) {
            if ("mdt-clinical".equals(resource.name())) {
                McpRuntimeRegistry.ensureConnected(resource);
            }
        }

        String status = service.getStatusMap().get("mdt-clinical");
        assertThat(status)
                .as("MCP status (connected/reconnecting/failed): %s", status)
                .isIn("connected", "reconnecting");
        if ("connected".equals(status)) {
            assertThat(service.getToolCallbacks()).isNotEmpty();
        }
    }

    @Test
    void agentScopeBundleIncludesMdtClinical() {
        AgentInfo agent = mdtmsAgent();
        assertThat(BundleRootResolver.resolveBundleRefsForAgent(agent).stream()
                .map(r -> r.bundleId())).contains("agent-mdtms");
        assertThat(RuntimeAssetsLoader.loadMergedFor(agent).mcps())
                .extracting(McpResource::name)
                .contains("mdt-clinical");
    }

    private static AgentInfo mdtmsAgent() {
        return AgentInfo.builder()
                .name("mdtms")
                .options(Map.of(
                        com.winning.ihs.agentrt.core.memory.MemoryWorkspaceScope.OPTION_DGSPACE_AGENT_ID,
                        "mdtms"))
                .build();
    }

    private static void applyMergedMcps(AgentInfo agent) {
        for (McpResource resource : RuntimeAssetsLoader.loadMergedFor(agent).mcps()) {
            McpRuntimeRegistry.applyScopedMcp(resource);
        }
    }
}
