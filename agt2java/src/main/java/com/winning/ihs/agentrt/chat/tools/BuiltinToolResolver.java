package com.winning.ihs.agentrt.chat.tools;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.policy.AgentResourceAllow;
import com.winning.ihs.agentrt.asset.policy.ToolsPolicy;
import com.winning.ihs.agentrt.asset.avatar.AvatarInfo;
import com.winning.ihs.agentrt.tools.mem.MemoryToolSupport;
import org.springframework.ai.tool.ToolCallback;

import java.util.ArrayList;
import java.util.List;

/** 内置工具：内存工具开关与 agent tools 策略。 */
public final class BuiltinToolResolver {

    private static final Logger log = LoggerFactory.getLogger(BuiltinToolResolver.class);

    private BuiltinToolResolver() {
    }

    public static void stripDisabledMemoryTools(List<ToolCallback> callbacks) {
        if (MemoryToolSupport.isEnabled()) {
            return;
        }
        stripMemoryTools(callbacks);
    }

    /** 数字分身不使用记忆 — 移除 memory_* / session_search 工具。 */
    public static void stripAvatarMemoryTools(List<ToolCallback> callbacks, AgentInfo agent) {
        if (!AvatarInfo.isAvatar(agent)) {
            return;
        }
        stripMemoryTools(callbacks);
    }

    private static void stripMemoryTools(List<ToolCallback> callbacks) {
        callbacks.removeIf(cb -> MemoryToolSupport.isMemoryTool(cb.getToolDefinition().name()));
    }

    public static List<ToolCallback> applyResourcePolicy(List<ToolCallback> callbacks, AgentInfo agent) {
        if (!needsResolveTimeFilter(agent)) {
            return callbacks;
        }
        List<ToolCallback> filtered = new ArrayList<>(callbacks.size());
        for (ToolCallback callback : callbacks) {
            String name = callback.getToolDefinition().name();
            if (isBridgeExempt(agent, name) || AgentResourceAllow.isCallableBuiltinTool(agent, name)) {
                filtered.add(callback);
            }
        }
        log.debug("Agent {} builtin tool policy applied, {} callbacks remaining", agent.getName(), filtered.size());
        return filtered;
    }

    /** Plan 等：tools.allow 为显式白名单（无 *），仅向模型暴露 ALLOW 工具。 */
    public static boolean usesExplicitToolAllowList(AgentInfo agent) {
        if (agent == null || agent.getTools() == null) {
            return false;
        }
        List<String> allow = agent.getTools().getAllow();
        return allow != null && !allow.isEmpty() && !allow.contains("*");
    }

    static boolean needsResolveTimeFilter(AgentInfo agent) {
        if (agent == null || !AgentResourceAllow.hasToolPolicy(agent)) {
            return false;
        }
        if (usesExplicitToolAllowList(agent)) {
            return true;
        }
        ToolsPolicy tools = agent.getTools();
        return hasNonWildcardEntries(tools.getDeny()) || hasNonWildcardEntries(tools.getAsk());
    }

    private static boolean isBridgeExempt(AgentInfo agent, String toolName) {
        return AgentResourceAllow.isMcpBuiltinBridgeExempt(agent, toolName)
                || AgentResourceAllow.isCliBuiltinBridgeExempt(agent, toolName)
                || AgentResourceAllow.isRestBuiltinBridgeExempt(agent, toolName)
                || AgentResourceAllow.isDbBuiltinBridgeExempt(agent, toolName)
                || AgentResourceAllow.isDiscoveryBridgeExempt(agent, toolName);
    }

    private static boolean hasNonWildcardEntries(List<String> entries) {
        if (entries == null || entries.isEmpty()) {
            return false;
        }
        for (String entry : entries) {
            if (entry != null && !entry.isBlank() && !"*".equals(entry)) {
                return true;
            }
        }
        return false;
    }
}
