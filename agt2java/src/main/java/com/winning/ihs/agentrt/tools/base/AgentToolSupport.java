package com.winning.ihs.agentrt.tools.base;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** AgentTool 与 Spring AI ToolCallback 之间的适配工具 */
public final class AgentToolSupport {

    private AgentToolSupport() {
    }

    public static ToolCallback wrapAnnotated(Object delegate, ToolInfo info) {
        ToolCallback callback = findCallback(delegate, info.getId());
        return wrapCallback(callback, info);
    }

    public static ToolCallback wrapCallback(ToolCallback callback, ToolInfo info) {
        String prompt = info.resolvePrompt(AgentRTProp.INSTANCE.getLanguage());
        if (callback instanceof CallbackInvoke existing && prompt.equals(existing.getToolDefinition().description())) {
            return existing;
        }
        return new CallbackInvoke(callback, prompt);
    }

    public static AbstractAgentTool fromCallback(ToolCallback callback) {
        return fromCallback(callback, BatchEligibility.ALLOW);
    }

    public static AbstractAgentTool fromCallback(ToolCallback callback, BatchEligibility batchEligibility) {
        return AbstractAgentTool.bind(callback, batchEligibility);
    }

    public static List<AbstractAgentTool> fromCallbacks(List<ToolCallback> callbacks) {
        return callbacks.stream().map(AgentToolSupport::fromCallback).toList();
    }

    public static ToolInfo fromAnnotated(Object delegate, String shortDescription, String promptEn, String promptZh) {
        ToolDefinition def = ToolCallbacks.from(delegate)[0].getToolDefinition();
        return ToolInfo.builder()
                .id(def.name())
                .description(shortDescription != null && !shortDescription.isBlank()
                        ? shortDescription
                        : def.description())
                .parameters(def.inputSchema())
                .promptEn(promptEn)
                .promptZh(promptZh)
                .build();
    }

    public static ToolCallback findCallback(Object delegate, String toolId) {
        return findCallback(ToolCallbacks.from(delegate), toolId);
    }

    public static ToolCallback findCallback(ToolCallback[] callbacks, String toolId) {
        return Arrays.stream(callbacks)
                .filter(cb -> cb.getToolDefinition().name().equals(toolId))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "No ToolCallback named '" + toolId + "'"));
    }

    public static Set<String> batchDeniedIds(List<AgentTool> tools) {
        return tools.stream()
                .filter(tool -> tool.batchEligibility() == BatchEligibility.DENY)
                .map(AgentTool::id)
                .collect(Collectors.toSet());
    }
}
