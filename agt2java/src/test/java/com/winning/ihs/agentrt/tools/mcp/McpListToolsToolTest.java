package com.winning.ihs.agentrt.tools.mcp;

import com.winning.ihs.agentrt.core.mcpsdk.McpClientInfo;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class McpListToolsToolTest {

    @Test
    void resolveServerByName() {
        List<McpClientInfo> clients = List.of(
                new McpClientInfo("tfs", "local", "connected", "http://localhost/tfs", Map.of(),
                        List.of("a"), List.of(), List.of()));
        Optional<McpClientInfo> found = McpListToolsTool.resolveServer(clients, "tfs");
        assertThat(found).isPresent();
        assertThat(found.get().name).isEqualTo("tfs");
    }

    @Test
    void resolveServerByUrl() {
        List<McpClientInfo> clients = List.of(
                new McpClientInfo("tfs", "local", "connected", "http://localhost/tfs", Map.of(),
                        List.of(), List.of(), List.of()));
        Optional<McpClientInfo> found = McpListToolsTool.resolveServer(clients, "http://localhost/tfs");
        assertThat(found).isPresent();
        assertThat(found.get().name).isEqualTo("tfs");
    }

    @Test
    void resolveServerReturnsEmptyWhenNotFound() {
        assertThat(McpListToolsTool.resolveServer(List.of(), "missing")).isEmpty();
    }
}
