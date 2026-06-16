package com.winning.ihs.agentrt.chat.prompt;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SystemPromptBuilderMcpTest {

    @Test
    void mcpUsageBlockEmptyWhenNoMcpService() {
        assertThat(SystemPromptBuilder.buildMcpUsageBlock(null)).isEmpty();
    }
}
