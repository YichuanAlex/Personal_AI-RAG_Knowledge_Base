package com.winning.ihs.agentrt.core.mcpsdk;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class McpClientServiceFilterConnectedTest {

    private McpClientService service;

    @BeforeEach
    void setUp() {
        service = new McpClientService();
    }

    @AfterEach
    void tearDown() {
        if (service != null) {
            service.destroy();
        }
        McpClientService.INSTANCE = null;
    }

    @Test
    void filterConnectedServersReturnsOnlyConnected() {
        service.getStatusMap().put("a", "connected");
        service.getStatusMap().put("b", "connecting");
        service.getStatusMap().put("c", "failed");
        service.getStatusMap().put("d", "reconnecting");

        Set<String> filtered = service.filterConnectedServers(List.of("a", "b", "c", "d", "missing"));

        assertThat(filtered).containsExactly("a");
        assertThat(service.isServerConnected("a")).isTrue();
        assertThat(service.isServerConnected("b")).isFalse();
        assertThat(service.isServerConnected(null)).isFalse();
    }

    @Test
    void filterConnectedServersEmptyInput() {
        assertThat(service.filterConnectedServers(null)).isEmpty();
        assertThat(service.filterConnectedServers(List.of())).isEmpty();
    }
}
