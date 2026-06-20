package com.winning.ihs.agentrt.tools.srch;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ToolSearchResultFormatterTest {

    @Test
    void restHitsWorkflowUsesRestBridge() throws Exception {
        ToolSearchHit hit = new ToolSearchHit(
                ToolFamily.REST,
                "winning-winex-bmts-integration-aaio__default__queryAdminDepartmentAllByExampleUsingPOST_1",
                0.5,
                "queryAdminDepartmentAllByExampleUsingPOST_1",
                "行政科室列表",
                ToolSearchHit.metaOf("partition", "winning-winex-bmts-integration-aaio"));
        String json = ToolSearchResultFormatter.format("科室", List.of(hit), null);
        assertThat(json).contains("\"help\" : \"rest_help\"");
        assertThat(json).contains("\"invoke\" : \"rest_call\"");
        assertThat(json).contains("rest_help(same tool_key) → rest_call");
    }

    @Test
    void mcpHitsWorkflowUsesMcpBridge() throws Exception {
        ToolSearchHit hit = new ToolSearchHit(
                ToolFamily.MCP,
                "tushare_trade_cal",
                0.5,
                "trade_cal",
                "交易日历",
                ToolSearchHit.metaOf("server", "tushare"));
        String json = ToolSearchResultFormatter.format("trade cal", List.of(hit), null);
        assertThat(json).contains("\"help\" : \"mcp_help\"");
        assertThat(json).contains("\"invoke\" : \"mcp_call\"");
        assertThat(json).contains("mcp_help(same tool_key) → mcp_call");
    }

    @Test
    void restMisrouteFromMcpReturnsRedirect() {
        String msg = ToolFamilyRoutingHints.restMisrouteFromMcp(
                "winning-winex-bmts-integration-aaio__default__queryAdminDepartmentAllByExampleUsingPOST_1",
                true);
        assertThat(msg).contains("REST");
        assertThat(msg).contains("rest_help");
        assertThat(msg).contains("mcp_help");
    }
}
