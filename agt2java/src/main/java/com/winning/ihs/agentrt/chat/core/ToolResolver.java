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
import java.util.Map;

/**
 * 工具解析器 — 根据 agent 和 template 配置解析可用的 ToolCallback 列表。
 *
 * 从 LoopTurn.java 提取：resolveToolCallbacks()。
 *
 * MCP 工具三层路由（设计文档 2.1）：
 *   - MCP 工具数 < threshold → 全量注入所有 MCP 工具，移除 mcp_search
 *   - MCP 工具数 ≥ threshold → 仅注入 mcp_search，System Prompt 注入 server 概要
 */
public class ToolResolver {

    private static final Logger log = LoggerFactory.getLogger(ToolResolver.class); // 日志器

    /**
     * 解析工具回调 — 对应 TS ResolveTools.resolveTools。
     *
     * @param agent                AgentInfo
     * @param template             PromptTemplate（含 enableTools 配置）
     * @param builtinToolCallbacks 内置工具回调列表
     * @return 最终的 ToolCallback 列表
     */
    public static List<ToolCallback> resolveToolCallbacks(AgentInfo agent, PromptTemplate template,
                                                           List<ToolCallback> builtinToolCallbacks) {
        List<ToolCallback> callbacks = new ArrayList<>(builtinToolCallbacks);

        if (template.getEnabledTools() != null && !template.getEnabledTools().isEmpty()) {
            Set<String> enabledSet = new HashSet<>(template.getEnabledTools());
            if (!enabledSet.contains("*")) {
                callbacks = callbacks.stream()
                        .filter(cb -> enabledSet.contains(cb.getToolDefinition().name()))
                        .collect(java.util.stream.Collectors.toList());
            }
        }

        // MCP 工具三层路由：根据阈值决定注入模式
        try {
            List<ToolCallback> mcpTools = McpClientService.INSTANCE.getToolCallbacks();
            int mcpToolCount = (mcpTools != null) ? mcpTools.size() : 0;
            int threshold = AgentRTProp.INSTANCE.getMcpSearchThreshold();

            if (mcpToolCount > 0 && mcpToolCount < threshold) {
                // Layer 1 模式：全量注入 MCP 工具，移除 mcp_search
                callbacks.addAll(mcpTools);
                callbacks.removeIf(cb -> "mcp_search".equals(cb.getToolDefinition().name()));
                log.debug("MCP full-inject mode: {} tools (< threshold {})", mcpToolCount, threshold);
            } else if (mcpToolCount >= threshold) {
                // Layer 2+3 模式：仅保留 mcp_search，MCP 工具通过搜索发现
                // mcp_search 已在 builtinToolCallbacks 中注册，无需额外添加
                // 移除所有 MCP 工具回调（它们通过 mcp_search 间接调用）
                callbacks.removeIf(cb -> "mcp_search".equals(cb.getToolDefinition().name())
                        && false); // keep mcp_search, but remove nothing from builtins
                log.debug("MCP search mode: {} tools (>= threshold {}), mcp_search enabled", mcpToolCount, threshold);
            }
            // mcpToolCount == 0: 移除 mcp_search 和 mcp_call（没有 MCP 工具可搜索/调用）
            if (mcpToolCount == 0) {
                callbacks.removeIf(cb -> "mcp_search".equals(cb.getToolDefinition().name()));
                callbacks.removeIf(cb -> "mcp_call".equals(cb.getToolDefinition().name()));
            }
        } catch (Exception e) {
            log.debug("No MCP tools available: {}", e.getMessage());
            callbacks.removeIf(cb -> "mcp_search".equals(cb.getToolDefinition().name()));
            callbacks.removeIf(cb -> "mcp_call".equals(cb.getToolDefinition().name()));
        }

        if (agent != null && AgentResourceAllow.hasExplicitPolicy(agent)) {
            callbacks = callbacks.stream()
                    .filter(cb -> AgentResourceAllow.actionForResource(agent, cb.getToolDefinition().name())
                            == AgentResourceAllow.Action.ALLOW)
                    .collect(java.util.stream.Collectors.toList());
            log.info("Agent {} policy applied, {} callbacks remaining",
                    agent.getName(), callbacks.size());
        }

        return callbacks;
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