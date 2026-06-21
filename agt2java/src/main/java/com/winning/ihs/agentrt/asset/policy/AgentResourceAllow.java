package com.winning.ihs.agentrt.asset.policy;

import com.winning.ihs.agentrt.asset.agent.AgentInfo;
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

    /** MCP 调用桥 — 除 plan 外不纳入各 Agent tools.allow，运行时始终放行；发现统一走 tool_search。 */
    public static final Set<String> MCP_BUILTIN_BRIDGE_TOOLS = Set.of(
            "mcp_status", "mcp_help", "mcp_call", "mcp_list_tools");

    /** MCP 执行/诊断桥 — 有 mcp.allow 即保留，不依赖 server 已连接。 */
    public static final Set<String> MCP_RETAIN_WHEN_ALLOWED = Set.of(
            "mcp_status", "mcp_help", "mcp_call", "mcp_list_tools");

    /** CLI 调用桥 — 除 plan 外始终放行；发现统一走 tool_search。 */
    public static final Set<String> CLI_BUILTIN_BRIDGE_TOOLS = Set.of("cli_tool");

    /** Rest 调用桥 — 除 plan 外始终放行；发现统一走 tool_search。 */
    public static final Set<String> REST_BUILTIN_BRIDGE_TOOLS = Set.of(
            "rest_status", "rest_help", "rest_call", "rest_list_tools");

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
        if (agent == null || agent.getTools() == null) return Action.ALLOW;
        return toAction(PolicyEvaluator.evaluate(agent.getTools(), toolName));
    }

    public static Action actionForSkill(AgentInfo agent, String skillName) {
        if (agent == null || agent.getSkills() == null) return Action.ALLOW;
        return toAction(PolicyEvaluator.evaluate(agent.getSkills(), skillName));
    }

    public static Action actionForA2ui(AgentInfo agent, String formId) {
        if (agent == null || agent.getA2ui() == null) return Action.ALLOW;
        A2uiPolicy a2ui = agent.getA2ui();
        if (matchA2uiTarget(a2ui.getDeny(), formId)) return Action.DENY;
        if (matchA2uiTarget(a2ui.getAllow(), formId)) return Action.ALLOW;
        if (matchA2uiTarget(a2ui.getAsk(), formId)) return Action.ASK;
        if (hasExplicitAllowList(a2ui.getAllow())) return Action.DENY;
        return Action.ALLOW;
    }

    public static Action actionForRest(AgentInfo agent, String partitionCode) {
        return evaluateNamedPolicy(agent != null ? agent.getRest() : null, partitionCode, Action.ALLOW);
    }

    public static Action actionForDb(AgentInfo agent, String datasourceName) {
        return evaluateNamedPolicy(agent != null ? agent.getDbs() : null, datasourceName, Action.ALLOW);
    }

    public static Action actionForJob(AgentInfo agent, String jobName) {
        return evaluateNamedPolicy(agent != null ? agent.getJobs() : null, jobName, Action.ALLOW);
    }

    private static Action evaluateNamedPolicy(ListPolicy policy, String name, Action defaultWhenMissing) {
        if (policy == null) {
            return defaultWhenMissing;
        }
        return toAction(PolicyEvaluator.evaluate(policy, name));
    }

    private static Action toAction(PolicyEvaluator.Action action) {
        return switch (action) {
            case ALLOW -> Action.ALLOW;
            case DENY -> Action.DENY;
            case ASK -> Action.ASK;
        };
    }

    public static Action actionForMcpServer(AgentInfo agent, String serverName) {
        if (agent == null || agent.getMcp() == null) {
            return Action.ALLOW;
        }
        return toAction(PolicyEvaluator.evaluate(agent.getMcp(), serverName));
    }

    public static Action actionForMcpTool(AgentInfo agent, String mcpToolName) {
        if (agent == null) {
            return Action.ALLOW;
        }
        String serverName = resolveMcpServerNameForTool(mcpToolName, agent);
        if (serverName.isEmpty()) {
            return hasExplicitMcpServerAllow(agent) ? Action.DENY : Action.ALLOW;
        }
        return actionForMcpServer(agent, serverName);
    }

    /** 连接器/UI：该 MCP server 是否在 agent 策略中可见（deny 剔除，allow/ask 保留）。 */
    public static boolean isAllowedMcpServer(AgentInfo agent, String serverName) {
        return actionForMcpServer(agent, serverName) != Action.DENY;
    }

    private static boolean hasExplicitAllowList(java.util.List<String> allow) {
        return allow != null && !allow.isEmpty() && !allow.contains("*");
    }

    private static boolean hasExplicitMcpServerAllow(AgentInfo agent) {
        if (agent == null || agent.getMcp() == null) {
            return false;
        }
        return hasExplicitAllowList(agent.getMcp().getAllow());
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
        return hasEntries(mcp.getAllow()) || hasEntries(mcp.getDeny()) || hasEntries(mcp.getAsk());
    }

    public static boolean hasRestPolicy(AgentInfo agent) {
        return hasListPolicy(agent != null ? agent.getRest() : null);
    }

    public static boolean hasDbPolicy(AgentInfo agent) {
        return hasListPolicy(agent != null ? agent.getDbs() : null);
    }

    public static boolean hasJobPolicy(AgentInfo agent) {
        return hasListPolicy(agent != null ? agent.getJobs() : null);
    }

    public static boolean isAllowedRest(AgentInfo agent, String partitionCode) {
        if (!hasRestPolicy(agent)) {
            return true;
        }
        return actionForRest(agent, partitionCode) != Action.DENY;
    }

    public static boolean isAllowedDb(AgentInfo agent, String datasourceName) {
        if (!hasDbPolicy(agent)) {
            return true;
        }
        return actionForDb(agent, datasourceName) != Action.DENY;
    }

    public static boolean isAllowedJob(AgentInfo agent, String jobName) {
        if (!hasJobPolicy(agent)) {
            return true;
        }
        return actionForJob(agent, jobName) != Action.DENY;
    }

    private static boolean hasListPolicy(ListPolicy policy) {
        if (policy == null) {
            return false;
        }
        return hasEntries(policy.getAllow()) || hasEntries(policy.getDeny()) || hasEntries(policy.getAsk());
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
        if (mcp.getAllow() != null) {
            keys.addAll(mcp.getAllow());
        }
        if (mcp.getDeny() != null) {
            keys.addAll(mcp.getDeny());
        }
        if (mcp.getAsk() != null) {
            keys.addAll(mcp.getAsk());
        }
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
}
