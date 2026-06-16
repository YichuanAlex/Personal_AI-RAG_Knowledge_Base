package com.winning.ihs.agentrt.core.agents;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import com.winning.ihs.agentrt.core.mcpsdk.McpToolKeys;
import com.winning.ihs.agentrt.tools.srch.ToolDiscoverySupport;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Agent resource allow — mirrors TS agent/agents/AgentResourceAllow.ts 1:1.
 */
public class AgentResourceAllow {

    /** MCP 发现/调用桥 — 除 plan 外不纳入各 Agent tools.allow，运行时始终放行。 */
    public static final Set<String> MCP_BUILTIN_BRIDGE_TOOLS = Set.of(
            "mcp_status", "mcp_search", "mcp_help", "mcp_call");

    /** CLI 发现/调用桥 — 除 plan 外始终放行。 */
    public static final Set<String> CLI_BUILTIN_BRIDGE_TOOLS = Set.of(
            "cli_search", "cli_tool");

    /** Rest 发现/调用桥 — 除 plan 外始终放行。 */
    public static final Set<String> REST_BUILTIN_BRIDGE_TOOLS = Set.of(
            "rest_status", "rest_list_services", "rest_search", "rest_help", "rest_call");

    /** DB 发现/执行桥 — 除 plan 外始终放行。 */
    public static final Set<String> DB_BUILTIN_BRIDGE_TOOLS = Set.of(
            "db_status", "db_schema", "db_help", "db_query");

    /** 统一工具发现桥 — 除 plan 外始终放行。 */
    public static final Set<String> DISCOVERY_BRIDGE_TOOLS = ToolDiscoverySupport.DISCOVERY_BRIDGE_TOOLS;

    public enum Action {
        ALLOW, DENY, ASK
    }

    /** 是否跳过 Agent 工具白名单（仅 MCP 内置桥；plan 智能体仍禁止）。 */
    public static boolean isMcpBuiltinBridgeExempt(AgentInfo agent, String toolName) {
        if (toolName == null || !MCP_BUILTIN_BRIDGE_TOOLS.contains(toolName)) {
            return false;
        }
        return agent == null || !"plan".equalsIgnoreCase(agent.getName());
    }

    /** 是否跳过 Agent 工具白名单（CLI 内置桥；plan 智能体仍禁止）。 */
    public static boolean isCliBuiltinBridgeExempt(AgentInfo agent, String toolName) {
        if (toolName == null || !CLI_BUILTIN_BRIDGE_TOOLS.contains(toolName)) {
            return false;
        }
        return agent == null || !"plan".equalsIgnoreCase(agent.getName());
    }

    /** 是否跳过 Agent 工具白名单（Rest 内置桥；plan 智能体仍禁止）。 */
    public static boolean isRestBuiltinBridgeExempt(AgentInfo agent, String toolName) {
        if (toolName == null || !REST_BUILTIN_BRIDGE_TOOLS.contains(toolName)) {
            return false;
        }
        return agent == null || !"plan".equalsIgnoreCase(agent.getName());
    }

    /** 是否跳过 Agent 工具白名单（DB 内置桥；plan 智能体仍禁止）。 */
    public static boolean isDbBuiltinBridgeExempt(AgentInfo agent, String toolName) {
        if (toolName == null || !DB_BUILTIN_BRIDGE_TOOLS.contains(toolName)) {
            return false;
        }
        return agent == null || !"plan".equalsIgnoreCase(agent.getName());
    }

    /** 是否跳过 Agent 工具白名单（统一 tool_search 桥；plan 智能体仍禁止）。 */
    public static boolean isDiscoveryBridgeExempt(AgentInfo agent, String toolName) {
        if (toolName == null || !DISCOVERY_BRIDGE_TOOLS.contains(toolName)) {
            return false;
        }
        return agent == null || !"plan".equalsIgnoreCase(agent.getName());
    }

    public static Action actionForTool(AgentInfo agent, String toolName) {
        if (isMcpBuiltinBridgeExempt(agent, toolName) || isCliBuiltinBridgeExempt(agent, toolName)
                || isRestBuiltinBridgeExempt(agent, toolName) || isDbBuiltinBridgeExempt(agent, toolName)
                || isDiscoveryBridgeExempt(agent, toolName)) {
            return Action.ALLOW;
        }
        if (agent == null || agent.getTools() == null) return Action.ASK;

        // 显式白名单（Ask/Plan/Explore）：具体 allow 优先于通配 deny("*")，对齐 PermissEvaluate last-match-wins
        if (hasExplicitAllowList(agent.getTools().getAllow())) {
            if (agent.getTools().getAllow() != null && matchesAny(toolName, agent.getTools().getAllow())) {
                return Action.ALLOW;
            }
            if (agent.getTools().getDeny() != null && matchesAny(toolName, agent.getTools().getDeny())) {
                return Action.DENY;
            }
            return Action.DENY;
        }

        if (agent.getTools().getDeny() != null && matchesAny(toolName, agent.getTools().getDeny())) {
            return Action.DENY;
        }
        if (agent.getTools().getAllow() != null && matchesAny(toolName, agent.getTools().getAllow())) {
            return Action.ALLOW;
        }
        if (agent.getTools().getAsk() != null && matchesAny(toolName, agent.getTools().getAsk())) {
            return Action.ASK;
        }
        return Action.ASK;
    }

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
        if (hasExplicitAllowList(agent.getSkills().getAllow())) return Action.DENY;
        return Action.ASK;
    }

    public static Action actionForA2ui(AgentInfo agent, String formId) {
        if (agent == null || agent.getA2ui() == null) return Action.ASK;

        if (matchA2uiTarget(agent.getA2ui().getDeny(), formId)) return Action.DENY;
        if (matchA2uiTarget(agent.getA2ui().getAllow(), formId)) return Action.ALLOW;
        if (matchA2uiTarget(agent.getA2ui().getAsk(), formId)) return Action.ASK;
        if (hasExplicitAllowList(agent.getA2ui().getAllow())) return Action.DENY;
        return Action.ASK;
    }

    public static Action actionForMcpTool(AgentInfo agent, String mcpToolName) {
        if (agent == null) {
            return Action.ASK;
        }
        String serverName = resolveMcpServerNameForTool(mcpToolName, agent);
        if (serverName.isEmpty()) {
            return hasExplicitMcpServerAllow(agent) ? Action.DENY : Action.ASK;
        }
        return isAllowedMcpServer(agent, serverName) ? Action.ALLOW : Action.DENY;
    }

    /** 连接器/UI：该 MCP server 是否在 agent 策略中显式绑定（allow 含 server 或通配 *）。 */
    public static boolean isAllowedMcpServer(AgentInfo agent, String serverName) {
        if (agent == null || serverName == null || serverName.isBlank()) {
            return false;
        }
        McpPolicy mcp = agent.getMcp();
        if (mcp == null) {
            return true;
        }
        if (mcp.getDeny() != null) {
            for (java.util.Map.Entry<String, java.util.List<String>> entry : mcp.getDeny().entrySet()) {
                if (!mcpServerPolicyKeyMatches(entry.getKey(), serverName, null)) {
                    continue;
                }
                java.util.List<String> patterns = entry.getValue();
                if (patterns != null && patterns.contains("*")) {
                    return false;
                }
            }
        }
        java.util.Map<String, java.util.List<String>> allow = mcp.getAllow();
        if (allow == null || allow.isEmpty()) {
            return true;
        }
        if (allow.containsKey("*")) {
            return true;
        }
        return allow.containsKey(serverName);
    }

    private static boolean hasExplicitAllowList(java.util.List<String> allow) {
        return allow != null && !allow.isEmpty() && !allow.contains("*");
    }

    private static boolean hasExplicitMcpAllow(java.util.Map<String, java.util.List<String>> allow) {
        if (allow == null || allow.isEmpty()) return false;
        return allow.values().stream().anyMatch(list -> list != null && !list.isEmpty());
    }

    private static boolean hasExplicitMcpServerAllow(AgentInfo agent) {
        if (agent == null || agent.getMcp() == null) {
            return false;
        }
        java.util.Map<String, java.util.List<String>> allow = agent.getMcp().getAllow();
        return allow != null && !allow.isEmpty();
    }

    private static boolean matchA2uiTarget(java.util.List<String> patterns, String formId) {
        if (patterns == null || formId == null) return false;
        String fileName = formId;
        int slash = Math.max(formId.lastIndexOf('/'), formId.lastIndexOf('\\'));
        if (slash >= 0) fileName = formId.substring(slash + 1);
        String stem = fileName.endsWith(".json") ? fileName.substring(0, fileName.length() - 5) : fileName;
        for (String pattern : patterns) {
            if (pattern.equals("*") || pattern.equals(formId) || pattern.equals(fileName) || pattern.equals(stem)) {
                return true;
            }
        }
        return false;
    }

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

    /**
     * 统一资源权限路由 — 内置工具走 {@link #actionForTool}；
     * MCP 运行时工具仅校验 server 是否可见（工具级权限由 MCP 服务端控制）。
     */
    public static Action actionForResource(AgentInfo agent, String toolName) {
        if (isMcpBuiltinBridgeExempt(agent, toolName) || isCliBuiltinBridgeExempt(agent, toolName)
                || isRestBuiltinBridgeExempt(agent, toolName) || isDbBuiltinBridgeExempt(agent, toolName)
                || isDiscoveryBridgeExempt(agent, toolName)) {
            return Action.ALLOW;
        }
        // agent tools 策略中的内置工具名优先于 MCP 路由，避免 plan_exit 被解析成 MCP server=plan
        if (isAgentNativeToolName(agent, toolName)) {
            return actionForTool(agent, toolName);
        }
        if (agent != null && agent.getMcp() != null && isMcpRuntimeToolName(agent, toolName)) {
            return actionForMcpTool(agent, toolName);
        }
        return actionForTool(agent, toolName);
    }

    /** 工具名是否出现在 agent tools 策略的具体条目（非通配 *）— 表示内置工具而非 MCP 动态名。 */
    static boolean isAgentNativeToolName(AgentInfo agent, String toolName) {
        if (agent == null || agent.getTools() == null || toolName == null || toolName.isBlank()) {
            return false;
        }
        ToolsPolicy tools = agent.getTools();
        return matchesSpecificToolName(toolName, tools.getAllow())
                || matchesSpecificToolName(toolName, tools.getDeny())
                || matchesSpecificToolName(toolName, tools.getAsk());
    }

    private static boolean matchesSpecificToolName(String name, List<String> patterns) {
        if (patterns == null || name == null) {
            return false;
        }
        for (String pattern : patterns) {
            if (pattern == null || "*".equals(pattern)) {
                continue;
            }
            if (pattern.equals(name)
                    || (pattern.endsWith("*") && name.startsWith(pattern.substring(0, pattern.length() - 1)))) {
                return true;
            }
        }
        return false;
    }

    /** Agent 是否配置了 tools 或 mcp 策略（含 allow:["*"]+deny 默认模式）。 */
    public static boolean hasExplicitPolicy(AgentInfo agent) {
        return hasToolPolicy(agent) || hasMcpPolicy(agent);
    }

    /** agent.md tools 段是否配置了 allow/deny/ask（非空即视为启用池内策略）。 */
    public static boolean hasToolPolicy(AgentInfo agent) {
        if (agent == null || agent.getTools() == null) {
            return false;
        }
        ToolsPolicy tools = agent.getTools();
        return hasEntries(tools.getAllow()) || hasEntries(tools.getDeny()) || hasEntries(tools.getAsk());
    }

    /** agent.md skills 段是否配置了 allow/deny/ask。 */
    public static boolean hasSkillPolicy(AgentInfo agent) {
        if (agent == null || agent.getSkills() == null) {
            return false;
        }
        SkillsPolicy skills = agent.getSkills();
        return hasEntries(skills.getAllow()) || hasEntries(skills.getDeny()) || hasEntries(skills.getAsk());
    }

    /** agent.md a2ui 段是否配置了 allow/deny/ask。 */
    public static boolean hasA2uiPolicy(AgentInfo agent) {
        if (agent == null || agent.getA2ui() == null) {
            return false;
        }
        A2uiPolicy a2ui = agent.getA2ui();
        return hasEntries(a2ui.getAllow()) || hasEntries(a2ui.getDeny()) || hasEntries(a2ui.getAsk());
    }

    /** agent.md mcp 段是否配置了 allow/deny/ask。 */
    public static boolean hasMcpPolicy(AgentInfo agent) {
        if (agent == null || agent.getMcp() == null) {
            return false;
        }
        McpPolicy mcp = agent.getMcp();
        return hasExplicitMcpAllow(mcp.getAllow())
                || hasExplicitMcpMap(mcp.getDeny())
                || hasExplicitMcpMap(mcp.getAsk());
    }

    /** Scope 池内内置/桥接工具是否可注入 LLM（不走 MCP 路由，避免解析期 RPC）。 */
    public static boolean isCallableBuiltinTool(AgentInfo agent, String toolName) {
        return actionForTool(agent, toolName) == Action.ALLOW;
    }

    /** Scope 池内工具/MCP/CLI 是否可注入 LLM（仅 ALLOW）。 */
    public static boolean isCallableTool(AgentInfo agent, String toolName) {
        return actionForResource(agent, toolName) == Action.ALLOW;
    }

    /** Scope 池内技能是否可见（deny 剔除，allow/ask 保留）。 */
    public static boolean isVisibleSkill(AgentInfo agent, String skillName) {
        if (!hasSkillPolicy(agent)) {
            return true;
        }
        return actionForSkill(agent, skillName) != Action.DENY;
    }

    /** Scope 池内 A2UI 模板是否可见（deny 剔除，allow/ask 保留）。 */
    public static boolean isVisibleA2ui(AgentInfo agent, String formId) {
        if (!hasA2uiPolicy(agent)) {
            return true;
        }
        return actionForA2ui(agent, formId) != Action.DENY;
    }

    /** 模板路径/formId 是否允许访问 — mirrors TS isAllowedA2uiForm。 */
    public static boolean isAllowedA2uiForm(AgentInfo agent, String formIdOrPath) {
        return actionForA2ui(agent, formIdOrPath) != Action.DENY;
    }

    private static boolean hasEntries(List<String> list) {
        return list != null && !list.isEmpty();
    }

    /** @deprecated 使用 {@link #hasToolPolicy} */
    @Deprecated
    private static boolean hasExplicitToolPolicy(AgentInfo agent) {
        return hasToolPolicy(agent);
    }

    /** @deprecated 使用 {@link #hasMcpPolicy} */
    @Deprecated
    private static boolean hasExplicitMcpPolicy(AgentInfo agent) {
        return hasMcpPolicy(agent);
    }

    /** 工具名是否属于已知 MCP server 的运行时前缀（解析期跳过 tools 级策略）。 */
    public static boolean isMcpRuntimeToolName(String toolName, Collection<String> knownServers) {
        if (toolName == null || toolName.isBlank() || knownServers == null || knownServers.isEmpty()) {
            return false;
        }
        for (String server : knownServers) {
            if (server != null && !server.isBlank() && McpToolKeys.belongsToServer(toolName, server)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isMcpRuntimeToolName(AgentInfo agent, String toolName) {
        if (agent == null || agent.getMcp() == null) {
            return false;
        }
        return isMcpRuntimeToolName(toolName, knownMcpServerNames(agent));
    }

    private static Set<String> configuredMcpServerNames() {
        Set<String> configured = new LinkedHashSet<>(AgentRTProp.INSTANCE.getMcp().keySet());
        if (McpClientService.INSTANCE != null) {
            configured.addAll(McpClientService.INSTANCE.listClientNames());
        }
        return configured;
    }

    /** 解析期识别 MCP 运行时工具用的 server 名集合（配置 + 已连接 + agent MCP 策略键）。 */
    public static Set<String> knownMcpServerNames(AgentInfo agent) {
        Set<String> names = configuredMcpServerNames();
        if (agent != null && agent.getMcp() != null) {
            names.addAll(mcpPolicyServerKeys(agent.getMcp()));
        }
        names.remove("*");
        return names;
    }

    private static Set<String> mcpPolicyServerKeys(McpPolicy mcp) {
        Set<String> keys = new LinkedHashSet<>();
        if (mcp.getAllow() != null) keys.addAll(mcp.getAllow().keySet());
        if (mcp.getDeny() != null) keys.addAll(mcp.getDeny().keySet());
        if (mcp.getAsk() != null) keys.addAll(mcp.getAsk().keySet());
        return keys;
    }

    private static String resolveMcpServerName(String mcpToolName, AgentInfo agent) {
        Set<String> policyServers = agent != null && agent.getMcp() != null
                ? mcpPolicyServerKeys(agent.getMcp()) : Set.of();
        if (policyServers.contains("*")) {
            Set<String> configured = new LinkedHashSet<>(AgentRTProp.INSTANCE.getMcp().keySet());
            configured.addAll(policyServers);
            policyServers = configured;
        }
        return McpToolKeys.resolveServerName(mcpToolName, policyServers);
    }

    private static String resolveMcpServerNameForTool(String mcpToolName, AgentInfo agent) {
        return McpToolKeys.resolveServerName(mcpToolName, knownMcpServerNames(agent));
    }

    private static boolean mcpServerPolicyKeyMatches(String policyKey, String serverName, String mcpToolName) {
        if ("*".equals(policyKey)) {
            return true;
        }
        if (policyKey == null || policyKey.isBlank()) {
            return false;
        }
        if (serverName != null && !serverName.isBlank() && policyKey.equals(serverName)) {
            return true;
        }
        return mcpToolName != null && McpToolKeys.belongsToServer(mcpToolName, policyKey);
    }

    private static boolean hasExplicitMcpMap(Map<String, List<String>> map) {
        if (map == null || map.isEmpty()) return false;
        return map.values().stream().anyMatch(list -> list != null && !list.isEmpty());
    }

}
