package com.winning.ihs.agentrt.core.mcpsdk;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class McpClientServiceSummaryI18nTest {

    private String originalLanguage;

    @BeforeEach
    void save() {
        originalLanguage = AgentRTProp.INSTANCE.getLanguage();
    }

    @AfterEach
    void restore() {
        AgentRTProp.INSTANCE.setLanguage(originalLanguage);
    }

    @Test
    void buildServerSummaryUsesChineseWhenLanguageIsZh() {
        AgentRTProp.INSTANCE.setLanguage("ZH");
        McpClientService svc = new McpClientService();
        String summary = svc.buildServerSummary();
        assertThat(summary).contains("<mcp_usage>");
        assertThat(summary).contains("MCP 工具未全量注入");
        assertThat(summary).contains("tool_search");
        assertThat(summary).contains("mcp_help");
        assertThat(summary).doesNotContain("Individual MCP tools are NOT");
    }
}
