package com.winning.ihs.agentrt.tools.mcp;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.chat.tools.McpAgentScope;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import com.winning.ihs.agentrt.core.mcpsdk.McpToolInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class McpCallBridgeToolGateTest {

    private static final String SESSION = "ses_mcp_gate_test";
    private static final Map<String, Object> LOOKUP_SCHEMA = Map.of(
            "type", "object",
            "properties", Map.of(
                    "query", Map.of("type", "string", "description", "查询关键词"),
                    "market_range", Map.of("type", "string", "description", "市场范围")),
            "required", List.of("query"));

    private McpClientService original;

    @BeforeEach
    void setUp() {
        original = McpClientService.INSTANCE;
        McpHelpGate.clearForTest();
        RequestCtx.setCurrent(SESSION, "usr_test", null);
        McpAgentScope.setAllowedServersOverrideForTest(Set.of("tdx"));
    }

    @AfterEach
    void tearDown() {
        McpClientService.INSTANCE = original;
        McpHelpGate.clearForTest();
        RequestCtx.clear();
        McpAgentScope.clearAllowedServersOverrideForTest();
    }

    @Test
    void mcpCallRejectedWithoutPriorHelp() {
        stubToolService();

        McpCallBridgeTool bridge = new McpCallBridgeTool();
        String result = bridge.mcpCall("tdx_tdx_lookup_stock", "{\"query\":\"卫宁健康\"}");

        assertThat(result).startsWith("Error:");
        assertThat(result).contains("mcp_help");
    }

    @Test
    void mcpCallRejectsUnknownArgumentKeys() {
        stubToolService();
        new McpHelpTool().mcpHelp("tdx_tdx_lookup_stock");

        McpCallBridgeTool bridge = new McpCallBridgeTool();
        String result = bridge.mcpCall(
                "tdx_tdx_lookup_stock", "{\"keyword\":\"卫宁健康\",\"market_range\":\"AG\"}");

        assertThat(result).startsWith("Error:");
        assertThat(result).contains("keyword");
        assertThat(result).contains("query");
    }

    @Test
    void mcpCallRejectsMissingRequiredFields() {
        stubToolService();
        new McpHelpTool().mcpHelp("tdx_tdx_lookup_stock");

        McpCallBridgeTool bridge = new McpCallBridgeTool();
        String result = bridge.mcpCall("tdx_tdx_lookup_stock", "{\"market_range\":\"AG\"}");

        assertThat(result).startsWith("Error:");
        assertThat(result).contains("query");
    }

    @Test
    void mcpCallProceedsAfterHelpAndValidArgs() {
        McpClientService mock = stubToolService();
        new McpHelpTool().mcpHelp("tdx_tdx_lookup_stock");

        McpCallBridgeTool bridge = new McpCallBridgeTool();
        String result = bridge.mcpCall(
                "tdx_tdx_lookup_stock", "{\"query\":\"卫宁健康\",\"market_range\":\"AG\"}");

        assertThat(result).doesNotStartWith("Error:");
        assertThat(result).contains("ok");
        assertThat(((TrackingMcpClientService) mock).callCount).isEqualTo(1);
    }

    private static McpClientService stubToolService() {
        TrackingMcpClientService mock = new TrackingMcpClientService();
        McpClientService.INSTANCE = mock;
        return mock;
    }

    private static final class TrackingMcpClientService extends McpClientService {
        int callCount;

        @Override
        public java.util.Optional<McpToolInfo> findTool(String toolKey) {
            if ("tdx_tdx_lookup_stock".equals(toolKey)) {
                return java.util.Optional.of(new McpToolInfo(
                        "tdx_tdx_lookup_stock", "tdx_lookup_stock", "tdx", "lookup", LOOKUP_SCHEMA));
            }
            return java.util.Optional.empty();
        }

        @Override
        public String help(String toolKey) {
            return "{\"tool_key\":\"tdx_tdx_lookup_stock\",\"required\":[\"query\"]}";
        }

        @Override
        public io.modelcontextprotocol.spec.McpSchema.CallToolResult callTool(
                String clientName, String toolName, Map<String, Object> arguments) {
            callCount++;
            return new io.modelcontextprotocol.spec.McpSchema.CallToolResult(
                    List.of(new io.modelcontextprotocol.spec.McpSchema.TextContent("{\"ok\":true}")),
                    false, null, null);
        }
    }
}
