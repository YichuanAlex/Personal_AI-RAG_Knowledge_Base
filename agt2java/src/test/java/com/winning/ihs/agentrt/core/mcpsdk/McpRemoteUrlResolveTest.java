package com.winning.ihs.agentrt.core.mcpsdk;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class McpRemoteUrlResolveTest {

    @Test
    void tushareUrlPreservesQueryToken() {
        String url = "https://api.tushare.pro/mcp/?token=abc123";
        var target = McpConnectionManager.resolveRemoteTransportTarget(url);
        assertThat(target.baseUri()).isEqualTo("https://api.tushare.pro");
        assertThat(target.relativeEndpoint()).isEqualTo("/mcp/?token=abc123");
    }

    @Test
    void localMcpPathSplitsHostAndEndpoint() {
        String url = "http://127.0.0.1:8091/mcp";
        var target = McpConnectionManager.resolveRemoteTransportTarget(url);
        assertThat(target.baseUri()).isEqualTo("http://127.0.0.1:8091");
        assertThat(target.relativeEndpoint()).isEqualTo("/mcp");
    }

    @Test
    void hostOnlyUsesDefaultEndpoint() {
        String url = "http://127.0.0.1:8091";
        var target = McpConnectionManager.resolveRemoteTransportTarget(url);
        assertThat(target.baseUri()).isEqualTo(url);
        assertThat(target.relativeEndpoint()).isEqualTo("/mcp");
    }
}
