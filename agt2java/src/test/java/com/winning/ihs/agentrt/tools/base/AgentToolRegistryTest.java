package com.winning.ihs.agentrt.tools.base;

import com.winning.ihs.agentrt.tools.batch.BatchTool;
import com.winning.ihs.agentrt.tools.file.ReadTool;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AgentToolRegistryTest {

    @AfterEach
    void tearDown() {
        AgentToolRegistry.resetForTests();
    }

    @Test
    void readToolImplementsAgentToolContract() {
        ReadTool tool = new ReadTool();
        assertThat(tool.id()).isEqualTo("read");
        assertThat(tool.info().getId()).isEqualTo("read");
        assertThat(tool.batchEligibility()).isEqualTo(BatchEligibility.ALLOW);

        ToolCallback callback = tool.toCallback();
        assertThat(callback.getToolDefinition().name()).isEqualTo("read");
        assertThat(callback.getToolDefinition().description()).isNotBlank();
        assertThat(tool.localizedPrompt()).isEqualTo(ReadTool.prompt());
    }

    @Test
    void batchDeniedIdsCollectedFromRegistry() {
        AgentToolRegistry.setBuiltinTools(List.of(
                new ReadTool(),
                new BatchTool(),
                new TaskTool()));
        assertThat(AgentToolRegistry.batchDeniedToolIds())
                .contains("batch", "task")
                .doesNotContain("read");
    }

    @Test
    void customToolOverridesBuiltinCallback() {
        AgentToolRegistry.setBuiltinTools(List.of(new ReadTool()));
        ToolCallback custom = mock(ToolCallback.class);
        when(custom.getToolDefinition()).thenReturn(
                ToolDefinition.builder()
                        .name("read")
                        .description("custom")
                        .inputSchema("{}")
                        .build());
        AgentToolRegistry.registerCustom("read", custom);

        assertThat(AgentToolRegistry.allCallbacks()).hasSize(1);
        assertThat(AgentToolRegistry.allCallbacks().get(0)).isSameAs(custom);
    }

    @Test
    void registerCustomAddsToolId() {
        ToolCallback callback = mock(ToolCallback.class);
        when(callback.getToolDefinition()).thenReturn(
                ToolDefinition.builder().name("hello").description("hello").inputSchema("{}").build());
        AgentToolRegistry.registerCustom("hello", callback);

        assertThat(AgentToolRegistry.allToolIds()).contains("hello");
    }

    @Test
    void registerSameIdTwiceOverwritesFirst() {
        ToolCallback first = mock(ToolCallback.class);
        ToolCallback second = mock(ToolCallback.class);
        when(first.getToolDefinition()).thenReturn(
                ToolDefinition.builder().name("hello").description("first").inputSchema("{}").build());
        when(second.getToolDefinition()).thenReturn(
                ToolDefinition.builder().name("hello").description("second").inputSchema("{}").build());
        AgentToolRegistry.registerCustom("hello", first);
        AgentToolRegistry.registerCustom("hello", second);

        assertThat(AgentToolRegistry.allToolIds()).containsExactly("hello");
        assertThat(AgentToolRegistry.allCallbacks()).hasSize(1);
        assertThat(AgentToolRegistry.allCallbacks().get(0)).isSameAs(second);
    }
}
