package com.winning.ihs.agentrt.core.dgspace;

import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.McpConfig;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 使用工作区真实 dgspace/agents/mdtms 验证 mcp.yaml 注册（8091 需在线）。
 */
class MdtmsMcpYamlRegistrationTest {

    private static final Path WORKSPACE_DGSPACE =
            Path.of("/Users/kami/workspace/ihs_agtjava/dgspace");
    private static final Path MDTMS_MCP_YAML =
            WORKSPACE_DGSPACE.resolve("agents/mdtms/.agent/mcp/mcp.yaml");

    static boolean workspaceMdtmsMcpPresent() {
        return Files.isRegularFile(MDTMS_MCP_YAML);
    }

    private String originalRepoRoot;
    private Map<String, McpConfig> originalMcp;

    @BeforeEach
    void setUp() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        originalRepoRoot = props.getDgSpace().getRepoRoot();
        originalMcp = new HashMap<>(props.getMcp());
        props.getDgSpace().setRepoRoot(WORKSPACE_DGSPACE.toString());
        props.getDgSpace().getAgents().setUrl("file:///test-agents");
    }

    @AfterEach
    void tearDown() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.getDgSpace().setRepoRoot(originalRepoRoot);
        props.getMcp().clear();
        props.getMcp().putAll(originalMcp);
        McpClientService.INSTANCE = null;
    }

    @Test
    @EnabledIf("com.winning.ihs.agentrt.core.dgspace.MdtmsMcpYamlRegistrationTest#workspaceMdtmsMcpPresent")
    void registerFromRealMdtmsYaml() {
        List<String> servers = AgentDgSpaceMcpRegistrar.registerFromAgentDir(
                WORKSPACE_DGSPACE.resolve("agents/mdtms"), "mdtms");
        assertThat(servers).contains("mdt-clinical");
        McpConfig cfg = AgentRTProp.INSTANCE.getMcp().get("mdt-clinical");
        assertThat(cfg).isNotNull();
        assertThat(cfg.getUrl()).isEqualTo("http://127.0.0.1:8091/mcp");
        assertThat(cfg.isEnabled()).isTrue();
    }

    @Test
    @EnabledIf("com.winning.ihs.agentrt.core.dgspace.MdtmsMcpYamlRegistrationTest#workspaceMdtmsMcpPresent")
    void connectRealMdtClinicalWhenServerOnline() {
        AgentDgSpaceMcpRegistrar.registerFromAgentDir(
                WORKSPACE_DGSPACE.resolve("agents/mdtms"), "mdtms");
        McpClientService service = new McpClientService();
        AgentDgSpaceMcpRegistrar.connectRegisteredServers(List.of("mdt-clinical"));

        String status = service.getStatusMap().get("mdt-clinical");
        assertThat(status)
                .as("MCP status (connected/reconnecting/failed): %s", status)
                .isIn("connected", "reconnecting");
        if ("connected".equals(status)) {
            assertThat(service.getToolCallbacks()).isNotEmpty();
        }
    }

    @Test
    @EnabledIf("com.winning.ihs.agentrt.core.dgspace.MdtmsMcpYamlRegistrationTest#workspaceMdtmsMcpPresent")
    void agentScopeBundleIncludesMdtClinical() {
        AgentInfo agent = AgentInfo.builder()
                .name("mdtms")
                .options(Map.of(
                        com.winning.ihs.agentrt.core.memory.MemoryWorkspaceScope.OPTION_DGSPACE_AGENT_ID, "mdtms"))
                .build();
        var refs = DgSpaceRuntimeContext.resolveBundleRefsForAgent(agent);
        assertThat(refs.stream().map(r -> r.bundleId())).contains("agent-mdtms");

        var bundle = new com.winning.ihs.agentrt.core.bundle.BundleScopeService()
                .getBundleForAgent(agent);
        assertThat(bundle.mcps()).extracting(com.winning.ihs.agentrt.core.bundle.BundleMcpLoader.McpResource::name)
                .contains("mdt-clinical");
    }
}
