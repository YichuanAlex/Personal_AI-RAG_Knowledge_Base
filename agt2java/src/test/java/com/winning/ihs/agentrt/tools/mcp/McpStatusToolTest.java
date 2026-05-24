package com.winning.ihs.agentrt.tools.mcp;

import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import org.junit.jupiter.api.*;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class McpStatusToolTest {

    private McpStatusTool tool;

    @BeforeEach
    void setUp() {
        tool = new McpStatusTool();
    }

    @Nested
    class Execution {

        @Test
        void returnsServerList() {
            // McpClientService may not be initialized in unit test
            if (McpClientService.INSTANCE == null) {
                new McpClientService();
            }
            Map<String, Object> result = tool.mcpStatus();
            assertThat(result).containsEntry("code", 200);
            assertThat(result).containsKey("servers");
            assertThat(result).containsKey("count");
        }
    }
}