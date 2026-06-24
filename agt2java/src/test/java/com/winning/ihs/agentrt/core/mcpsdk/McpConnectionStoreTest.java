package com.winning.ihs.agentrt.core.mcpsdk;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.McpConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class McpConnectionStoreTest {

    private McpClientService service;
    private Map<String, McpConfig> originalMcp;

    @BeforeEach
    void setUp() {
        service = new McpClientService();
        originalMcp = AgentRTProp.INSTANCE.getMcp();
        AgentRTProp.INSTANCE.getMcp().clear();
        McpConfig config = new McpConfig();
        config.setType("local");
        config.setEnabled(true);
        AgentRTProp.INSTANCE.getMcp().put("demo", config);
    }

    @AfterEach
    void tearDown() {
        if (service != null) {
            service.destroy();
        }
        McpClientService.INSTANCE = null;
        AgentRTProp.INSTANCE.getMcp().clear();
        if (originalMcp != null) {
            AgentRTProp.INSTANCE.getMcp().putAll(originalMcp);
        }
    }

    @Test
    void listClientsReadsToolCacheWithLiveStatus() {
        service.getStatusMap().put("demo", "connected");
        service.seedToolNamesForTest("demo", List.of("tool_a", "tool_b"));

        List<McpClientInfo> first = service.listClients();
        List<McpClientInfo> second = service.listClients();

        assertThat(first).hasSize(1);
        assertThat(first.get(0).name).isEqualTo("demo");
        assertThat(first.get(0).status).isEqualTo("connected");
        assertThat(first.get(0).tools).containsExactly("tool_a", "tool_b");
        assertThat(second.get(0).name).isEqualTo(first.get(0).name);
        assertThat(second.get(0).status).isEqualTo(first.get(0).status);
        assertThat(second.get(0).tools).isEqualTo(first.get(0).tools);
    }

    @Test
    void listClientsBuildsFromStatusWhenNoToolsCached() {
        service.getStatusMap().put("demo", "disconnected");

        List<McpClientInfo> clients = service.listClients();

        assertThat(clients).hasSize(1);
        assertThat(clients.get(0).status).isEqualTo("disconnected");
        assertThat(clients.get(0).tools).isEmpty();
    }

    @Test
    void syncMcpStatusAsyncCanBeScheduled() {
        service.getStatusMap().put("demo", "disconnected");
        service.syncMcpStatusAsync();

        List<McpClientInfo> clients = service.listClients();
        assertThat(clients).hasSize(1);
        assertThat(clients.get(0).status).isEqualTo("disconnected");
    }
}
