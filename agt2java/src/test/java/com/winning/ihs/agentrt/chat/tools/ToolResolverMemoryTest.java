package com.winning.ihs.agentrt.chat.tools;

import com.winning.ihs.agentrt.chat.service.ChatTemplate;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.tools.mem.MemoryToolSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ToolResolverMemoryTest {

    @AfterEach
    void resetForceEnabled() {
        MemoryToolSupport.setForceEnabled(null);
    }

    @Test
    void memoryDisabledStripsMemoryToolsEvenWhenAgentAllowsThem() {
        MemoryToolSupport.setForceEnabled(false);
        AgentInfo agent = AgentInfo.builder()
                .name("test")
                .tools(com.winning.ihs.agentrt.asset.policy.ToolsPolicy.builder()
                        .allow(List.of("*"))
                        .build())
                .build();
        List<ToolCallback> builtins = List.of(
                stub("read"),
                stub("memory_search"),
                stub("memory_write"));

        List<ToolCallback> resolved = ToolResolver.resolveToolCallbacks(
                agent, ChatTemplate.defaultAsk(), builtins);

        assertThat(resolved).extracting(cb -> cb.getToolDefinition().name())
                .containsExactly("read");
    }

    @Test
    void memoryEnabledKeepsMemoryTools() {
        MemoryToolSupport.setForceEnabled(true);
        AgentInfo agent = AgentInfo.builder()
                .name("test")
                .tools(com.winning.ihs.agentrt.asset.policy.ToolsPolicy.builder()
                        .allow(List.of("*"))
                        .build())
                .build();
        List<ToolCallback> builtins = List.of(
                stub("read"),
                stub("memory_search"),
                stub("memory_write"));

        List<ToolCallback> resolved = ToolResolver.resolveToolCallbacks(
                agent, ChatTemplate.defaultAsk(), builtins);

        assertThat(resolved).extracting(cb -> cb.getToolDefinition().name())
                .containsExactlyInAnyOrder("read", "memory_search", "memory_write");
    }

    private static ToolCallback stub(String name) {
        return new ToolCallback() {
            @Override
            public ToolDefinition getToolDefinition() {
                return ToolDefinition.builder().name(name).description(name).inputSchema("{}").build();
            }

            @Override
            public String call(String toolInput) {
                return "{}";
            }
        };
    }
}
