package com.winning.ihs.agentrt.chat.core;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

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

        // 添加 MCP 客户端工具
        try {
            List<ToolCallback> mcpTools = McpClientService.INSTANCE.getToolCallbacks();
            if (mcpTools != null && !mcpTools.isEmpty()) {
                callbacks.addAll(mcpTools);
            }
        } catch (Exception e) {
            log.debug("No MCP tools available: {}", e.getMessage());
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