package com.winning.ihs.agentrt.chat.tools;

import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.agents.McpPolicy;
import com.winning.ihs.agentrt.core.agents.ToolsPolicy;
import com.winning.ihs.agentrt.core.bundle.BundleScopeService;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import com.winning.ihs.agentrt.core.mcpsdk.McpToolInfo;
import com.winning.ihs.agentrt.tools.mcp.McpCallBridgeTool;
import com.winning.ihs.agentrt.tools.mcp.McpHelpTool;
import com.winning.ihs.agentrt.tools.srch.McpFamilySearcher;
import com.winning.ihs.agentrt.tools.srch.ToolFamily;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class McpAgentScopeEnforcementTest {

    private static final Path WORKSPACE_DGSPACE =
            Path.of("/Users/admin/Documents/agentrt/agentrt/dgspace");

    static boolean workspaceDgspacePresent() {
        return Files.isDirectory(WORKSPACE_DGSPACE.resolve("agents/npcx"))
                && Files.isDirectory(WORKSPACE_DGSPACE.resolve("system/mcp"));
    }

    private String originalRepoRoot;
    private BundleScopeService bundleScopeService;
    private McpClientService originalMcpService;

    @BeforeEach
    void setUp() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        originalRepoRoot = props.getDgSpace().getRepoRoot();
        props.getDgSpace().setRepoRoot(WORKSPACE_DGSPACE.toString());
        bundleScopeService = new BundleScopeService();
        bundleScopeService.invalidateAll();
        originalMcpService = McpClientService.INSTANCE;
        McpAgentScope.clearAllowedServersOverrideForTest();
    }

    @AfterEach
    void tearDown() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.getDgSpace().setRepoRoot(originalRepoRoot);
        if (bundleScopeService != null) {
            bundleScopeService.invalidateAll();
        }
        McpClientService.INSTANCE = originalMcpService;
        McpAgentScope.clearAllowedServersOverrideForTest();
    }

    @Test
    @EnabledIf("com.winning.ihs.agentrt.chat.tools.McpAgentScopeEnforcementTest#workspaceDgspacePresent")
    void buildAgentScopeExcludesTushare() {
        AgentInfo build = agent("build", Map.of("*", List.of("*")));
        Set<String> servers = McpAgentScope.allowedServers(build);

        assertThat(servers).contains("img", "tfs");
        assertThat(servers).doesNotContain("tushare-mcp", "tdx");
    }

    @Test
    @EnabledIf("com.winning.ihs.agentrt.chat.tools.McpAgentScopeEnforcementTest#workspaceDgspacePresent")
    void npcxAgentScopeIncludesFinanceMcps() {
        AgentInfo npcx = agent("npcx", Map.of("*", List.of("*")));
        Set<String> servers = McpAgentScope.allowedServers(npcx);

        assertThat(servers).contains("tdx", "tushare-mcp", "img", "tfs");
    }

    @Test
    void mcpCallRejectsOutOfScopeServer() {
        McpClientService mock = new McpClientService() {
            @Override
            public java.util.Optional<McpToolInfo> findTool(String toolKey) {
                return java.util.Optional.of(
                        new McpToolInfo("tushare_mcp_daily", "daily", "tushare-mcp", "daily bars"));
            }
        };
        McpClientService.INSTANCE = mock;
        McpAgentScope.setAllowedServersOverrideForTest(Set.of("tfs", "img"));

        McpCallBridgeTool bridge = new McpCallBridgeTool();
        String result = bridge.mcpCall("tushare_mcp_daily", "{}");

        assertThat(result).startsWith("Error:");
        assertThat(result).contains("tushare-mcp");
    }

    @Test
    void mcpHelpRejectsOutOfScopeServer() {
        McpClientService mock = new McpClientService() {
            @Override
            public java.util.Optional<McpToolInfo> findTool(String toolKey) {
                return java.util.Optional.of(
                        new McpToolInfo("tushare_mcp_daily", "daily", "tushare-mcp", "daily bars"));
            }
        };
        McpClientService.INSTANCE = mock;
        McpAgentScope.setAllowedServersOverrideForTest(Set.of("tfs", "img"));

        McpHelpTool help = new McpHelpTool();
        String result = help.mcpHelp("tushare_mcp_daily");

        assertThat(result).startsWith("Error:");
        assertThat(result).contains("tushare-mcp");
    }

    @Test
    void mcpFamilySearcherFiltersByAgentScope() {
        McpClientService mock = new McpClientService() {
            @Override
            public java.util.List<McpToolInfo> getToolInfoList() {
                return List.of(
                        new McpToolInfo("tushare_mcp_daily", "daily", "tushare-mcp", "daily"),
                        new McpToolInfo("tfs_work_item", "work_item", "tfs", "tfs item"));
            }
        };
        McpClientService.INSTANCE = mock;
        McpAgentScope.setAllowedServersOverrideForTest(Set.of("tfs", "img"));

        McpFamilySearcher searcher = new McpFamilySearcher();
        var hits = searcher.search("work item", null, 10, agent("build", Map.of("*", List.of("*"))));

        assertThat(hits).isNotEmpty();
        assertThat(hits).allMatch(h -> h.family() == ToolFamily.MCP);
        assertThat(hits.stream().map(h -> h.toolKey()).toList()).containsExactly("tfs_work_item");
    }

    private static AgentInfo agent(String name, Map<String, List<String>> mcpAllow) {
        return AgentInfo.builder()
                .name(name)
                .tools(ToolsPolicy.builder().allow(List.of("*")).build())
                .mcp(McpPolicy.builder().allow(mcpAllow).build())
                .build();
    }
}
