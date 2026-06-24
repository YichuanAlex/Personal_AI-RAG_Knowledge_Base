package com.winning.ihs.agentrt.chat.tools;

import com.winning.ihs.agentrt.chat.service.ChatTemplate;
import com.winning.ihs.agentrt.asset.builtin.PlanAgent;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ToolResolverPlanTest {

    @Test
    void planAgentUsesExplicitAllowList() {
        assertThat(ToolResolver.usesExplicitToolAllowList(PlanAgent.build().info())).isTrue();
    }

    @Test
    void planAllowListExcludesWebsearch() {
        var agent = PlanAgent.build().info();
        List<ToolCallback> builtins = List.of(
                stub("websearch"),
                stub("todo_add"),
                stub("read"),
                stub("ask_question")
        );
        ChatTemplate template = new ChatTemplate();
        template.setAgentName("plan");
        template.setEnabledTools(agent.getTools().getAllow());

        List<ToolCallback> resolved = ToolResolver.resolveToolCallbacks(
                agent, template, builtins);

        assertThat(resolved).extracting(cb -> cb.getToolDefinition().name())
                .containsExactlyInAnyOrder("websearch", "todo_add", "read", "ask_question");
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
