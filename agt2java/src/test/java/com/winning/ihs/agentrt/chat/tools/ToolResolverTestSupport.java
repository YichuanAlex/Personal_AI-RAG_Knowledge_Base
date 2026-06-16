package com.winning.ihs.agentrt.chat.tools;

import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;

import java.util.ArrayList;
import java.util.List;

final class ToolResolverTestSupport {

    private ToolResolverTestSupport() {
    }

    static ToolCallback stub(String name) {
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

    static List<ToolCallback> manyTools(String prefix, int count) {
        List<ToolCallback> tools = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            tools.add(stub(prefix + i));
        }
        return tools;
    }

    static List<ToolCallback> namedTools(String... names) {
        return List.of(names).stream().map(ToolResolverTestSupport::stub).toList();
    }
}
