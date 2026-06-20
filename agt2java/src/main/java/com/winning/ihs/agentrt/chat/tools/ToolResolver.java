package com.winning.ihs.agentrt.chat.tools;

import com.winning.ihs.agentrt.chat.service.ChatTemplate;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import org.springframework.ai.tool.ToolCallback;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 工具解析编排器 — 委托各工具族解析器，汇总为最终 ToolCallback 列表。
 *
 * @see BuiltinToolResolver 内置工具
 * @see McpToolResolver MCP 工具（按 server 可见性）
 * @see CliToolResolver CLI 工具
 * @see RestToolResolver Rest 工具
 */
public final class ToolResolver {

    private ToolResolver() {
    }

    /** 解析工具回调 — 对应 TS ResolveTools.resolveTools。 */
    public static List<ToolCallback> resolveToolCallbacks(
            AgentInfo agent,
            ChatTemplate template,
            List<ToolCallback> builtinToolCallbacks) {
        List<ToolCallback> callbacks = new ArrayList<>(builtinToolCallbacks);
        BuiltinToolResolver.stripDisabledMemoryTools(callbacks);
        BuiltinToolResolver.stripAvatarMemoryTools(callbacks, agent);
        callbacks = BuiltinToolResolver.applyResourcePolicy(callbacks, agent);

        Set<String> mcpServers = McpToolResolver.resolveAllowedServersForAgent(agent);
        ResolveFamilies families = resolveExternalFamilies(agent, callbacks, mcpServers);
        callbacks = EnabledToolsFilter.apply(callbacks, agent, template, families);
        return SessionConnToolFilter.apply(callbacks, mcpServers);
    }

    private static ResolveFamilies resolveExternalFamilies(
            AgentInfo agent,
            List<ToolCallback> callbacks,
            Set<String> mcpServers) {
        return new ResolveFamilies(
                McpToolResolver.resolve(agent, callbacks, mcpServers),
                CliToolResolver.resolve(agent, callbacks),
                RestToolResolver.resolve(agent, callbacks));
    }

    /** Plan 等：tools.allow 为显式白名单（无 *）。 */
    public static boolean usesExplicitToolAllowList(AgentInfo agent) {
        return BuiltinToolResolver.usesExplicitToolAllowList(agent);
    }

    /** 当前 agent 可见的 MCP server 集合（测试与连接器对齐用）。 */
    public static Set<String> resolveAllowedMcpServersForAgent(AgentInfo agent) {
        return McpToolResolver.resolveAllowedServersForAgent(agent);
    }
}
