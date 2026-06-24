package com.winning.ihs.agentrt.chat.tools;

import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import org.springframework.ai.tool.ToolCallback;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** ToolResolver 族解析器共用的列表操作。 */
final class ToolResolverOps {

    private ToolResolverOps() {
    }

    static void removeDiscoveryTools(List<ToolCallback> callbacks, Set<String> discoveryTools) {
        callbacks.removeIf(cb -> discoveryTools.contains(cb.getToolDefinition().name()));
    }

    static void removeNamedTool(List<ToolCallback> callbacks, String toolName) {
        callbacks.removeIf(cb -> toolName.equals(cb.getToolDefinition().name()));
    }

    static Set<String> toolNames(List<ToolCallback> callbacks) {
        return callbacks.stream()
                .map(cb -> cb.getToolDefinition().name())
                .collect(Collectors.toUnmodifiableSet());
    }

    /** 仅 plan 等显式白名单需要记录已注入工具名，避免大批量 MCP 工具构建巨型 Set。 */
    static Set<String> injectedNamesIfNeeded(AgentInfo agent, List<ToolCallback> injected) {
        if (agent == null || injected == null || injected.isEmpty()) {
            return Set.of();
        }
        if (!BuiltinToolResolver.usesExplicitToolAllowList(agent)) {
            return Set.of();
        }
        return toolNames(injected);
    }
}
