package com.winning.ihs.agentrt.core.mcpsdk;

import com.winning.ihs.agentrt.core.mcpsdk.McpToolInfo;
import com.winning.ihs.agentrt.core.mcpsdk.McpPromptInfo;
import com.winning.ihs.agentrt.core.mcpsdk.McpResourceInfo;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
    * CP3c — MCP 连接与工具发现验证
    * 验证 McpClientService 可以正常查询 MCP 服务器状态和工具回调
    * 即使 MCP 远端服务离线或未配置时也不应抛出异常
 */
@SpringBootTest(classes = com.winning.ihs.agentrt.app.main.AgentRTApplication.class)
@ActiveProfiles("local")
class McpConnectivityTest {

    @Autowired
    private McpClientService mcpClientService;

    @Test
    void shouldQueryMcpServerStatus() {
        List<McpClientInfo> servers = mcpClientService.listClients();
        assertThat(servers).isNotNull();

        System.out.println("[CP3c] MCP servers total: " + servers.size());
        if (servers.isEmpty()) {
            System.out.println("[CP3c] No MCP servers configured (expected when mcp section absent in config)");
        } else {
            servers.forEach(s ->
                System.out.println("  - " + s.getName() + ": type=" + s.type + ", status=" + s.status));
        }
    }

    @Test
    void shouldGetToolCallbacksWithoutException() {
        List<org.springframework.ai.tool.ToolCallback> toolCallbacks =
                mcpClientService.getToolCallbacks();
        assertThat(toolCallbacks).isNotNull();

        if (!toolCallbacks.isEmpty()) {
            System.out.println("[CP3c] MCP tools discovered: " + toolCallbacks.size());
            toolCallbacks.forEach(tc ->
                System.out.println("  - " + tc.getToolDefinition().name()));
        } else {
            System.out.println("[CP3c] No MCP tools discovered (MCP server offline or not configured)");
        }
    }

    @Test
    void shouldAggregateToolsWithoutException() {
        List<McpToolInfo> tools = mcpClientService.aggregateTools();
        assertThat(tools).isNotNull();

        System.out.println("[CP3c] Aggregated MCP tools: " + tools.size());
    }

    @Test
    void shouldAggregatePromptsWithoutException() {
        List<McpPromptInfo> prompts = mcpClientService.aggregatePrompts();
        assertThat(prompts).isNotNull();

        System.out.println("[CP3c] Aggregated MCP prompts: " + prompts.size());
    }

    @Test
    void shouldAggregateResourcesWithoutException() {
        List<McpResourceInfo> resources = mcpClientService.aggregateResources();
        assertThat(resources).isNotNull();

        System.out.println("[CP3c] Aggregated MCP resources: " + resources.size());
    }

    @Test
    void clientMapShouldBeAccessible() {
        var clients = mcpClientService.getClients();
        assertThat(clients).isNotNull();

        System.out.println("[CP3c] Active MCP clients in map: " + clients.size());
    }

    @Test
    void statusMapShouldBeAccessible() {
        var statusMap = mcpClientService.getStatusMap();
        assertThat(statusMap).isNotNull();

        System.out.println("[CP3c] MCP client status entries: " + statusMap.size());
    }
}