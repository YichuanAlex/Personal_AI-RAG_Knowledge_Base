package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.chat.tools.McpAgentScope;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.policy.McpPolicy;
import com.winning.ihs.agentrt.asset.policy.ToolsPolicy;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.ToolDiscoveryConfig;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientInfo;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class SystemPromptBuilderMcpTest {

    private McpClientService originalService;
    private String originalLanguage;
    private int originalThreshold;
    private ToolDiscoveryConfig originalDiscovery;

    @BeforeEach
    void setUp() {
        originalService = McpClientService.INSTANCE;
        originalLanguage = AgentRTProp.INSTANCE.getLanguage();
        originalThreshold = AgentRTProp.INSTANCE.getMcpSearchThreshold();
        originalDiscovery = AgentRTProp.INSTANCE.getDiscovery();
        AgentRTProp.INSTANCE.setLanguage("zh");
        McpAgentScope.clearAllowedServersOverrideForTest();
    }

    @AfterEach
    void tearDown() {
        McpClientService.INSTANCE = originalService;
        AgentRTProp.INSTANCE.setLanguage(originalLanguage);
        AgentRTProp.INSTANCE.setMcpSearchThreshold(originalThreshold);
        AgentRTProp.INSTANCE.setDiscovery(originalDiscovery);
        McpAgentScope.clearAllowedServersOverrideForTest();
    }

    @Test
    void mcpUsageBlockEmptyWhenNoMcpService() {
        McpClientService.INSTANCE = null;
        assertThat(McpPromptBuilder.buildMcpUsageBlock(agent())).isEmpty();
    }

    @Test
    void mcpUsageBlockDirectModeBelowThreshold() {
        installMockService(5, List.of(
                client("tfs", 2, "connected"),
                client("img", 3, "connected"),
                client("tushare-mcp", 10, "disconnected")));
        McpAgentScope.setAllowedServersOverrideForTest(Set.of("tfs", "img"));

        String block = McpPromptBuilder.buildMcpUsageBlock(agent());

        assertThat(block).contains("<mcp_usage>");
        assertThat(block).contains("MCP 工具已注入工具列表");
        assertThat(block).contains("见 <mcp_inventory>");
        assertThat(block).contains("mcp_list_tools");
        assertThat(block).doesNotContain("<mcp_tools>");
        assertThat(block).doesNotContain("<mcp_servers>");
        assertThat(block).contains("mcp_status");
        assertThat(block).doesNotContain("tool_search");
    }

    @Test
    void mcpUsageBlockSearchModeUsesToolSearch() {
        installMockService(50, List.of(client("tfs", 50, "connected")));
        McpAgentScope.setAllowedServersOverrideForTest(Set.of("tfs"));

        String block = McpPromptBuilder.buildMcpUsageBlock(agent());

        assertThat(block).contains("<mcp_usage>");
        assertThat(block).contains("MCP 工具未全量注入");
        assertThat(block).contains("tool_search");
        assertThat(block).contains("mcp_call");
        assertThat(block).doesNotContain("mcp_search");
        assertThat(block).contains("<mcp_inventory>");
    }

    @Test
    void mcpInventoryListsReadyAndNotReadySections() {
        installMockService(50, List.of(
                client("tfs", 50, "connected"),
                client("img", 3, "connected"),
                client("tushare-mcp", 10, "disconnected")));
        McpAgentScope.setAllowedServersOverrideForTest(Set.of("tfs", "img", "tushare-mcp"));

        String block = McpPromptBuilder.buildMcpInventoryBlock(agent());

        assertThat(block).contains("<mcp_inventory>");
        assertThat(block).contains("mcp_list_tools");
        assertThat(block).contains("【可调用");
        assertThat(block).contains("【未就绪");
        assertThat(block).contains("**tfs**");
        assertThat(block).contains("**tushare-mcp**");
        assertThat(block).contains("汇总：共 3 个 MCP");
        assertThat(block).doesNotContain("<available_mcp>");
    }

    @Test
    void mcpInventoryEmptyWhenNoMcpService() {
        McpClientService.INSTANCE = null;
        assertThat(McpPromptBuilder.buildMcpInventoryBlock(agent())).isEmpty();
    }

    @Test
    void deferredCatalogUsesMcpUsageNotMcpServers() {
        installMockService(50, List.of(client("tfs", 50, "connected")));
        McpAgentScope.setAllowedServersOverrideForTest(Set.of("tfs"));

        String block = ToolSearchPromptBuilder.buildDeferredCatalogSummaries(agent());

        assertThat(block).contains("<mcp_usage>");
        assertThat(block).doesNotContain("<mcp_servers>");
        assertThat(block).doesNotContain("<mcp_tools>");
    }

    private static void installMockService(int toolCount, List<McpClientInfo> clients) {
        McpClientService mock = new McpClientService() {
            @Override
            public int countToolsForServers(Collection<String> serverNames) {
                return toolCount;
            }

            @Override
            public List<McpClientInfo> listClients() {
                return clients;
            }

            @Override
            public boolean isServerConnected(String name) {
                return clients.stream()
                        .anyMatch(c -> name.equals(c.name) && "connected".equals(c.status));
            }
        };
        McpClientService.INSTANCE = mock;
    }

    private static McpClientInfo client(String name, int toolCount, String status) {
        List<String> tools = java.util.stream.IntStream.range(0, toolCount)
                .mapToObj(i -> "tool" + i)
                .toList();
        return new McpClientInfo(
                name,
                "local",
                status,
                "http://localhost/" + name,
                Map.of(),
                tools,
                List.of(),
                List.of());
    }

    private static AgentInfo agent() {
        return AgentInfo.builder()
                .name("build")
                .tools(ToolsPolicy.builder().allow(List.of("*")).build())
                .mcp(McpPolicy.builder().allow(List.of("*")).build())
                .build();
    }
}
