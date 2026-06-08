package com.winning.ihs.agentrt.chat.core;

import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.ToolCallback;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SystemPromptBuilderMcpTest {

    private McpClientService originalInstance;

    @AfterEach
    void restoreInstance() {
        McpClientService.INSTANCE = originalInstance;
    }

    @Test
    void mcpUsageBlockEmptyWhenNoMcpService() {
        originalInstance = McpClientService.INSTANCE;
        McpClientService.INSTANCE = new McpClientService() {
            @Override
            public List<ToolCallback> getToolCallbacks() {
                return List.of();
            }
        };
        assertThat(SystemPromptBuilder.buildMcpUsageBlock()).isEmpty();
    }
}
