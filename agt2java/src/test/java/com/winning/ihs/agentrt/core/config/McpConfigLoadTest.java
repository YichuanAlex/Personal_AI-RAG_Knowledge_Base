package com.winning.ihs.agentrt.core.config;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class McpConfigLoadTest {

    @Test
    void localProfileLoadsTushareMcpHeaders() {
        McpConfig cfg = AgentRTProp.INSTANCE.getMcp().get("tushareMcp");
        assertThat(cfg).isNotNull();
        assertThat(cfg.getUrl()).contains("api.tushare.pro/mcp/?token=");
    }
}
