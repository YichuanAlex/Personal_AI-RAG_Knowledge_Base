package com.winning.ihs.agentrt.core.connector;

import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.agents.McpPolicy;
import com.winning.ihs.agentrt.core.bundle.BundleScopeService;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.McpConfig;
import com.winning.ihs.agentrt.core.memory.MemoryWorkspaceScope;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class ConnectorServiceMcpScopeTest {

    private static final Path WORKSPACE_DGSPACE =
            Path.of("/Users/admin/Documents/agentrt/agentrt/dgspace");

    static boolean workspaceDgspacePresent() {
        return Files.isDirectory(WORKSPACE_DGSPACE.resolve("agents/npcx"))
                && Files.isDirectory(WORKSPACE_DGSPACE.resolve("agents/mdtms"));
    }

    @TempDir
    Path tempDir;

    private String originalRepoRoot;
    private Map<String, McpConfig> originalMcp;
    private BundleScopeService bundleScopeService;

    @BeforeEach
    void setUp() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        originalRepoRoot = props.getDgSpace().getRepoRoot();
        originalMcp = new HashMap<>(props.getMcp());
        props.getDgSpace().setRepoRoot(WORKSPACE_DGSPACE.toString());
        bundleScopeService = new BundleScopeService();
        bundleScopeService.invalidateAll();
    }

    @AfterEach
    void tearDown() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.getDgSpace().setRepoRoot(originalRepoRoot);
        props.getMcp().clear();
        props.getMcp().putAll(originalMcp);
        if (bundleScopeService != null) {
            bundleScopeService.invalidateAll();
        }
    }

    @Test
    @EnabledIf("com.winning.ihs.agentrt.core.connector.ConnectorServiceMcpScopeTest#workspaceDgspacePresent")
    void mdtmsBundleDoesNotIncludeNpcxFinanceMcps() {
        AgentInfo mdtms = agent("mdtms", Map.of("mdt-clinical", List.of("*")));
        Set<String> scoped = bundleScopeService.getBundleForAgent(mdtms).mcpServerNames();

        assertThat(scoped).contains("mdt-clinical");
        assertThat(scoped).doesNotContain("tdx", "tushare-mcp");
    }

    @Test
    @EnabledIf("com.winning.ihs.agentrt.core.connector.ConnectorServiceMcpScopeTest#workspaceDgspacePresent")
    void npcxBundleIncludesFinanceMcps() {
        AgentInfo npcx = agent("npcx", Map.of("*", List.of("*")));
        Set<String> scoped = bundleScopeService.getBundleForAgent(npcx).mcpServerNames();

        assertThat(scoped).contains("tdx", "tushare-mcp");
    }

    @Test
    @EnabledIf("com.winning.ihs.agentrt.core.connector.ConnectorServiceMcpScopeTest#workspaceDgspacePresent")
    void listForMdtmsOmitsNpcxFinanceConnectors() {
        AgentInfo mdtms = agent("mdtms", Map.of("mdt-clinical", List.of("*")));
        Map<String, Object> payload = ConnectorService.listForAgent(mdtms, null);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) payload.get("items");
        Set<String> mcpIds = items.stream()
                .filter(item -> "mcp".equals(item.get("kind")))
                .map(item -> String.valueOf(item.get("id")))
                .collect(Collectors.toSet());

        assertThat(mcpIds).contains("mdt-clinical");
        assertThat(mcpIds).doesNotContain("tdx", "tushare-mcp");
    }

    @Test
    @EnabledIf("com.winning.ihs.agentrt.core.connector.ConnectorServiceMcpScopeTest#workspaceDgspacePresent")
    void listForNpcxIncludesScopedFinanceMcpsWhenRuntimePropPartial() {
        AgentRTProp.INSTANCE.getMcp().clear();
        McpConfig enabled = new McpConfig();
        enabled.setEnabled(true);
        AgentRTProp.INSTANCE.getMcp().put("img", enabled);
        AgentRTProp.INSTANCE.getMcp().put("tfs", enabled);

        AgentInfo npcx = agent("npcx", Map.of("*", List.of("*")));
        Map<String, Object> payload = ConnectorService.listForAgent(npcx, null);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) payload.get("items");
        Set<String> mcpIds = items.stream()
                .filter(item -> "mcp".equals(item.get("kind")))
                .map(item -> String.valueOf(item.get("id")))
                .collect(Collectors.toSet());

        assertThat(mcpIds).contains("tdx", "tushare-mcp", "img", "tfs");
    }

    @Test
    @EnabledIf("com.winning.ihs.agentrt.core.connector.ConnectorServiceMcpScopeTest#workspaceDgspacePresent")
    void listForEmrqcOmitsOtherAgentMcps() {
        AgentInfo emrqc = agent("emrqc", Map.of("*", List.of("*")));
        Map<String, Object> payload = ConnectorService.listForAgent(emrqc, null);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) payload.get("items");
        Set<String> mcpIds = items.stream()
                .filter(item -> "mcp".equals(item.get("kind")))
                .map(item -> String.valueOf(item.get("id")))
                .collect(Collectors.toSet());

        assertThat(mcpIds).doesNotContain("mdt-clinical", "tdx", "tushare-mcp");
    }

    private static AgentInfo agent(String dirId, Map<String, List<String>> allow) {
        return AgentInfo.builder()
                .name(dirId)
                .options(Map.of(MemoryWorkspaceScope.OPTION_DGSPACE_AGENT_ID, dirId))
                .mcp(McpPolicy.builder().allow(allow).build())
                .build();
    }
}
