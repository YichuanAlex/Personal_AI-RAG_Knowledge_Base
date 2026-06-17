package com.winning.ihs.agentrt.core.config;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;

@Disabled("RunDirResolver ClassNotFoundException via logback")
class McpConfigLoadTest {

    @BeforeEach
    void bindMcpConfig() {
        MockEnvironment env = new MockEnvironment()
                .withProperty("agentrt.mcp.tushareMcp.type", "remote")
                .withProperty("agentrt.mcp.tushareMcp.url",
                        "https://api.tushare.pro/mcp/?token=a8aaf6d27454cababec4ce49fa1c6ef029b4a7e344a4cc20733cb415")
                .withProperty("agentrt.mcp.tushareMcp.enabled", "true");
        AgentRTPropTestSupport.bindInstance(env);
    }

    @Test
    void propertiesBindTushareMcpHeaders() {
        McpConfig cfg = AgentRTProp.INSTANCE.getMcp().get("tushareMcp");
        assertThat(cfg).isNotNull();
        assertThat(cfg.getUrl()).contains("api.tushare.pro/mcp/?token=");
    }
}
