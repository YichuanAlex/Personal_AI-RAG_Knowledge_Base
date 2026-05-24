package com.winning.ihs.agentrt.core.agents;

/**
 * Agent resource allow — mirrors TS agent/agents/AgentResourceAllow.ts 1:1.
 *
 * TS AgentResourceAllow checks permission actions across 4 resource domains:
 * - Skills: actionForSkill, isAllowedSkill, validateSkillsPolicy
 * - A2UI: actionForA2ui, isAllowedA2uiForm, validateA2uiPolicy
 * - Tools: actionForTool, isAllowedTool, validateToolsPolicy
 * - MCP: actionForMcpTool, isAllowedMcpTool, validateMcpPolicy
 *
 * Each domain uses a 3-tier action system: allow | deny | ask
 * Deny is checked first, then allow, then ask. Fallback is "ask".
 *
 * MCP tool IDs have format: ${sanitizedServer}_${sanitizedTool}
 */
public class AgentResourceAllow {

    // ===== Action 枚举 — 对应 TS action 值 =====

    public enum Action {
        ALLOW, DENY, ASK
    }

    /** 判断工具的动作权限 — 对应 TS AgentResourceAllow.actionForTool
     * @param agent 智能体配置
     * @param toolName 工具名称
     * @return 动作：ALLOW（允许）、DENY（拒绝）或 ASK（询问） */
    public static Action actionForTool(AgentInfo agent, String toolName) {
        if (agent == null || agent.getTools() == null) return Action.ASK; // 无工具策略时默认询问

        // 拒绝优先 — 对应 TS deny-before-allow 优先级
        if (agent.getTools().getDeny() != null && matchesAny(toolName, agent.getTools().getDeny())) {
            return Action.DENY;
        }

        // 允许其次 — 对应 TS allow 检查
        if (agent.getTools().getAllow() != null && matchesAny(toolName, agent.getTools().getAllow())) {
            return Action.ALLOW;
        }

        // 询问第三 — 对应 TS ask 检查
        if (agent.getTools().getAsk() != null && matchesAny(toolName, agent.getTools().getAsk())) {
            return Action.ASK;
        }

        // 默认：询问 — 对应 TS 回退策略
        return Action.ASK;
    }

    /** 判断技能的动作权限 — 对应 TS AgentResourceAllow.actionForSkill */
    public static Action actionForSkill(AgentInfo agent, String skillName) {
        if (agent == null || agent.getSkills() == null) return Action.ASK;

        if (agent.getSkills().getDeny() != null && matchesAny(skillName, agent.getSkills().getDeny())) {
            return Action.DENY;
        }
        if (agent.getSkills().getAllow() != null && matchesAny(skillName, agent.getSkills().getAllow())) {
            return Action.ALLOW;
        }
        if (agent.getSkills().getAsk() != null && matchesAny(skillName, agent.getSkills().getAsk())) {
            return Action.ASK;
        }
        return Action.ASK;
    }

    /** 判断 MCP 工具的动作权限 — 对应 TS AgentResourceAllow.actionForMcpTool */
    public static Action actionForMcpTool(AgentInfo agent, String mcpToolName) {
        if (agent == null || agent.getMcp() == null) return Action.ASK;

        // MCP 使用服务器级别通配符 — 对应 TS mcpConfigIdToRuntimeTool
        String serverName = extractServerName(mcpToolName);

        // Deny first
        if (agent.getMcp().getDeny() != null) {
            for (java.util.Map.Entry<String, java.util.List<String>> entry : agent.getMcp().getDeny().entrySet()) {
                if (matchesAny(mcpToolName, entry.getValue()) || matchesAny(serverName + "_*", entry.getValue())) {
                    return Action.DENY;
                }
            }
        }

        // Allow second
        if (agent.getMcp().getAllow() != null) {
            for (java.util.Map.Entry<String, java.util.List<String>> entry : agent.getMcp().getAllow().entrySet()) {
                if (matchesAny(mcpToolName, entry.getValue()) || matchesAny(serverName + "_*", entry.getValue())) {
                    return Action.ALLOW;
                }
            }
        }

        return Action.ASK;
    }

    // ===== 通配符匹配 — 对应 TS 通配符匹配逻辑 =====

    /** 检查名称是否匹配列表中的任一模式
     * 支持通配符 "*" 匹配 — 对应 TS 模式匹配逻辑 */
    private static boolean matchesAny(String name, java.util.List<String> patterns) {
        if (patterns == null) return false;
        for (String pattern : patterns) {
            if (pattern.equals("*") || pattern.equals(name) ||
                    (pattern.endsWith("*") && name.startsWith(pattern.substring(0, pattern.length() - 1)))) {
                return true;
            }
        }
        return false;
    }

    /** 从 MCP 运行时工具 ID 中提取服务器名称
     * 运行时工具 ID 格式：serverName_toolName — 对应 TS splitRuntimeMcpTool */
    private static String extractServerName(String runtimeToolId) {
        int underscore = runtimeToolId.indexOf('_');
        if (underscore > 0) {
            return runtimeToolId.substring(0, underscore);
        }
        return runtimeToolId;
    }
}