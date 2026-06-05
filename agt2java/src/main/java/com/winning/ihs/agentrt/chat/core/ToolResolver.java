package com.winning.ihs.agentrt.chat.core;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.agents.AgentResourceAllow;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import org.springframework.ai.tool.ToolCallback;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 工具解析器 — 根据 agent 和 template 配置解析可用的 ToolCallback 列表。
 *
 * 从 LoopTurn.java 提取：resolveToolCallbacks()。
 *
 * MCP 工具三层路由（设计文档 2.1）：
 *   - MCP 工具数 < threshold → 全量注入所有 MCP 工具，移除 mcp_search
 *   - MCP 工具数 ≥ threshold → 仅注入 mcp_search + mcp_call + mcp_status，System Prompt 注入 server 概要
 */
public class ToolResolver {

    private static final Logger log = LoggerFactory.getLogger(ToolResolver.class);

    private static final Set<String> MCP_DISCOVERY_TOOLS = AgentResourceAllow.MCP_BUILTIN_BRIDGE_TOOLS;

    /**
     * 解析工具回调 — 对应 TS ResolveTools.resolveTools。
     */
    public static List<ToolCallback> resolveToolCallbacks(AgentInfo agent, PromptTemplate template,
                                                           List<ToolCallback> builtinToolCallbacks) {
        List<ToolCallback> callbacks = new ArrayList<>(builtinToolCallbacks);

        int mcpToolCount = 0;
        Set<String> injectedMcpToolNames = Set.of();
        boolean searchMode = false;
        try {
            if (McpClientService.INSTANCE != null) {
                List<ToolCallback> mcpTools = McpClientService.INSTANCE.getToolCallbacks();
                mcpToolCount = (mcpTools != null) ? mcpTools.size() : 0;
                int threshold = AgentRTProp.INSTANCE.getMcpSearchThreshold();

                if (mcpToolCount > 0 && mcpToolCount < threshold) {
                    callbacks.addAll(mcpTools);
                    injectedMcpToolNames = mcpTools.stream()
                            .map(cb -> cb.getToolDefinition().name())
                            .collect(Collectors.toUnmodifiableSet());
                    callbacks.removeIf(cb -> "mcp_search".equals(cb.getToolDefinition().name()));
                    log.debug("MCP full-inject mode: {} tools (< threshold {})", mcpToolCount, threshold);
                } else if (mcpToolCount >= threshold) {
                    searchMode = true;
                    log.debug("MCP search mode: {} tools (>= threshold {}), mcp_search + mcp_call enabled",
                            mcpToolCount, threshold);
                }
                if (mcpToolCount == 0) {
                    callbacks.removeIf(cb -> MCP_DISCOVERY_TOOLS.contains(cb.getToolDefinition().name()));
                }
            } else {
                callbacks.removeIf(cb -> MCP_DISCOVERY_TOOLS.contains(cb.getToolDefinition().name()));
            }
        } catch (Exception e) {
            log.debug("No MCP tools available: {}", e.getMessage());
            callbacks.removeIf(cb -> MCP_DISCOVERY_TOOLS.contains(cb.getToolDefinition().name()));
        }

        callbacks = applyEnabledToolsFilter(callbacks, agent, template, mcpToolCount, searchMode, injectedMcpToolNames);

        if (agent != null && AgentResourceAllow.hasExplicitPolicy(agent)) {
            callbacks = callbacks.stream()
                    .filter(cb -> AgentResourceAllow.actionForResource(agent, cb.getToolDefinition().name())
                            == AgentResourceAllow.Action.ALLOW)
                    .collect(Collectors.toList());
            log.info("Agent {} policy applied, {} callbacks remaining",
                    agent.getName(), callbacks.size());
        }

        return callbacks;
    }

    private static List<ToolCallback> applyEnabledToolsFilter(List<ToolCallback> callbacks, AgentInfo agent,
                                                            PromptTemplate template, int mcpToolCount,
                                                            boolean searchMode, Set<String> injectedMcpToolNames) {
        if (template.getEnabledTools() == null || template.getEnabledTools().isEmpty()) {
            return callbacks;
        }
        Set<String> enabledSet = new HashSet<>(template.getEnabledTools());
        if (enabledSet.contains("*")) {
            return callbacks;
        }
        Set<String> alwaysAllow = new HashSet<>();
        if (mcpToolCount > 0 && (agent == null || !"plan".equalsIgnoreCase(agent.getName()))) {
            alwaysAllow.addAll(MCP_DISCOVERY_TOOLS);
        }
        if (searchMode) {
            alwaysAllow.addAll(MCP_DISCOVERY_TOOLS);
        } else if (mcpToolCount > 0) {
            alwaysAllow.addAll(injectedMcpToolNames);
        }
        return callbacks.stream()
                .filter(cb -> {
                    String name = cb.getToolDefinition().name();
                    return alwaysAllow.contains(name) || enabledSet.contains(name);
                })
                .collect(Collectors.toList());
    }

    /** Plan 等：tools.allow 为显式白名单（无 *），仅向模型暴露 ALLOW 工具。 */
    public static boolean usesExplicitToolAllowList(AgentInfo agent) {
        if (agent == null || agent.getTools() == null) {
            return false;
        }
        List<String> allow = agent.getTools().getAllow();
        return allow != null && !allow.isEmpty() && !allow.contains("*");
    }
}
