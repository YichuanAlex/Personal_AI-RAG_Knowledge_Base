package com.winning.ihs.agentrt.chat.tools;

import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.agents.McpPolicy;
import com.winning.ihs.agentrt.core.agents.ToolsPolicy;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.ToolCallback;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

class McpToolResolverConnectedOnlyTest {

    private McpClientService originalService;
    private TrackingMcpClientService trackingService;
    private int originalThreshold;

    @BeforeEach
    void setUp() {
        originalService = McpClientService.INSTANCE;
        originalThreshold = AgentRTProp.INSTANCE.getMcpSearchThreshold();
        AgentRTProp.INSTANCE.setMcpSearchThreshold(100);
        trackingService = new TrackingMcpClientService();
    }

    @AfterEach
    void tearDown() {
        if (trackingService != null) {
            trackingService.destroy();
        }
        McpClientService.INSTANCE = originalService;
        AgentRTProp.INSTANCE.setMcpSearchThreshold(originalThreshold);
    }

    @Test
    void resolveSkipsDisconnectedServersForToolLoad() {
        trackingService.getStatusMap().put("up", "connected");
        trackingService.getStatusMap().put("down", "failed");
        trackingService.stubToolCount = 3;

        AgentInfo agent = AgentInfo.builder()
                .name("test")
                .tools(ToolsPolicy.builder().allow(List.of("*")).build())
                .mcp(McpPolicy.builder().allow(java.util.Map.of("*", List.of("*"))).build())
                .build();
        List<ToolCallback> callbacks = new ArrayList<>(ToolResolverTestSupport.namedTools(
                "mcp_search", "mcp_call", "mcp_status", "read"));

        ToolFamilyResolution resolution = McpToolResolver.resolve(
                agent, callbacks, Set.of("up", "down"));

        assertThat(trackingService.countCalls).hasSize(1);
        assertThat(trackingService.countCalls.get(0)).containsExactly("up");
        assertThat(trackingService.loadCalls).hasSize(1);
        assertThat(trackingService.loadCalls.get(0)).containsExactly("up");
        assertThat(resolution.toolCount()).isEqualTo(3);
        assertThat(resolution.searchMode()).isFalse();
        assertThat(callbacks.stream().map(c -> c.getToolDefinition().name()).toList())
                .doesNotContain("mcp_search");
    }

    @Test
    void resolveReturnsEmptyWhenNoServerConnected() {
        trackingService.getStatusMap().put("down", "connecting");

        AgentInfo agent = AgentInfo.builder()
                .name("test")
                .tools(ToolsPolicy.builder().allow(List.of("*")).build())
                .build();
        List<ToolCallback> callbacks = new ArrayList<>(ToolResolverTestSupport.namedTools(
                "mcp_search", "mcp_call", "read"));

        ToolFamilyResolution resolution = McpToolResolver.resolve(
                agent, callbacks, Set.of("down"));

        assertThat(trackingService.countCalls).isEmpty();
        assertThat(resolution.toolCount()).isZero();
        assertThat(callbacks.stream().map(c -> c.getToolDefinition().name()).toList())
                .doesNotContain("mcp_search", "mcp_call");
    }

    private static final class TrackingMcpClientService extends McpClientService {
        final List<Set<String>> countCalls = new CopyOnWriteArrayList<>();
        final List<Set<String>> loadCalls = new CopyOnWriteArrayList<>();
        int stubToolCount;

        @Override
        public int countToolsForServers(Collection<String> serverNames) {
            countCalls.add(Set.copyOf(serverNames));
            return stubToolCount;
        }

        @Override
        public List<ToolCallback> getToolCallbacksForServers(Collection<String> serverNames) {
            loadCalls.add(Set.copyOf(serverNames));
            return ToolResolverTestSupport.manyTools("mcp_up_", stubToolCount);
        }
    }
}
