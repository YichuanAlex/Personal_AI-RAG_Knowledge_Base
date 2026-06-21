package com.winning.ihs.agentrt.base.service;

import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.group.EffectiveAgentResolver;
import com.winning.ihs.agentrt.asset.policy.AgentResourceAllow;
import com.winning.ihs.agentrt.asset.policy.McpPolicy;
import com.winning.ihs.agentrt.core.permiss.Rule;
import com.winning.ihs.agentrt.core.permiss.Ruleset;
import com.winning.ihs.agentrt.tools.base.ContextHolder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * 代理级别 Ruleset 构建器 — 从当前 agent 的 tools/skills/mcp/a2ui 策略构建权限规则集。
 *
 * <p>默认 allow；智能体策略仅贡献 deny 与显式 ask 规则。
 */
@Service
public class AgentRulesetBuilder {

    /** Spring 构造后设置静态实例 */
    public AgentRulesetBuilder() { INSTANCE = this; }
    /** 全局静态实例 */
    public static volatile AgentRulesetBuilder INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(AgentRulesetBuilder.class);

    /**
     * 从当前 agent 的 tools/skills/mcp/a2ui 策略构建权限规则集。
     */
    public Ruleset buildAgentRuleset() {
        String agentName = ContextHolder.getAgentName();
        if (agentName == null) {
            log.debug("No agent context in ToolContextHolder, skip agent-level rules");
            return new Ruleset();
        }

        String sessionId = ContextHolder.getSessionID();
        AgentInfo agent = EffectiveAgentResolver.resolveEffectiveAgent(sessionId, agentName);
        if (agent == null) {
            log.debug("Agent {} not found, skip agent-level rules", agentName);
            return new Ruleset();
        }

        List<Rule> rules = new ArrayList<>();

        if (agent.getTools() != null) {
            addDenyAskToolPolicyRuleset(rules, agent.getTools());
        }

        if (agent.getSkills() != null) {
            addDenyAskDomainPolicyRuleset(rules, "skills",
                    agent.getSkills().getDeny(), agent.getSkills().getAsk());
        }

        if (agent.getMcp() != null) {
            addDenyAskMcpPolicyRules(rules, agent.getMcp());
        }

        if (agent.getA2ui() != null) {
            addDenyAskDomainPolicyRuleset(rules, "a2ui",
                    agent.getA2ui().getDeny(), agent.getA2ui().getAsk());
        }

        // 内置桥：除 plan 外始终 allow（置于末尾，last-match-wins 覆盖通配 deny）
        if (!"plan".equalsIgnoreCase(agent.getName())) {
            appendBuiltinBridgeAllowRules(rules);
        }

        if (!rules.isEmpty()) {
            log.debug("Agent {} contributes {} policy rules to permission evaluation", agentName, rules.size());
        }
        return new Ruleset(rules);
    }

    private void appendBuiltinBridgeAllowRules(List<Rule> rules) {
        for (String bridge : AgentResourceAllow.MCP_BUILTIN_BRIDGE_TOOLS) {
            rules.add(new Rule(PermissionEvaluationService.mapToolToPermission(bridge), "*", "allow"));
        }
        for (String bridge : AgentResourceAllow.CLI_BUILTIN_BRIDGE_TOOLS) {
            rules.add(new Rule(PermissionEvaluationService.mapToolToPermission(bridge), "*", "allow"));
        }
        for (String bridge : AgentResourceAllow.REST_BUILTIN_BRIDGE_TOOLS) {
            rules.add(new Rule(PermissionEvaluationService.mapToolToPermission(bridge), "*", "allow"));
        }
        for (String bridge : AgentResourceAllow.DB_BUILTIN_BRIDGE_TOOLS) {
            rules.add(new Rule(PermissionEvaluationService.mapToolToPermission(bridge), "*", "allow"));
        }
        for (String bridge : AgentResourceAllow.DISCOVERY_BRIDGE_TOOLS) {
            rules.add(new Rule(PermissionEvaluationService.mapToolToPermission(bridge), "*", "allow"));
        }
    }

    private void addDenyAskToolPolicyRuleset(List<Rule> rules, com.winning.ihs.agentrt.asset.policy.ToolsPolicy policy) {
        java.util.function.Function<String, String> permissionFor = PermissionEvaluationService::mapToolToPermission;
        addWildcardPolicyRules(rules, policy.getDeny(), "deny", permissionFor);
        addSpecificPolicyRules(rules, policy.getDeny(), "deny", permissionFor);
        addSpecificPolicyRules(rules, policy.getAsk(), "ask", permissionFor);
    }

    private void addDenyAskDomainPolicyRuleset(List<Rule> rules, String permission,
                                               List<String> deny, List<String> ask) {
        addWildcardPolicyRules(rules, deny, "deny", ignored -> permission);
        addSpecificPolicyRules(rules, deny, "deny", ignored -> permission);
        addSpecificPolicyRules(rules, ask, "ask", ignored -> permission);
    }

    private void addWildcardPolicyRules(List<Rule> rules, List<String> patterns, String action,
                                        java.util.function.Function<String, String> permissionFor) {
        if (patterns == null) return;
        for (String pattern : patterns) {
            if ("*".equals(pattern)) {
                addPolicyRule(rules, pattern, action, permissionFor);
            }
        }
    }

    private void addSpecificPolicyRules(List<Rule> rules, List<String> patterns, String action,
                                        java.util.function.Function<String, String> permissionFor) {
        if (patterns == null) return;
        for (String pattern : patterns) {
            if (!"*".equals(pattern)) {
                addPolicyRule(rules, pattern, action, permissionFor);
            }
        }
    }

    /**
     * 内置工具策略 → 权限域规则（list/read 等映射到 read 域）。
     */
    public void addToolPolicyRules(List<Rule> rules, List<String> patterns, String action) {
        if (patterns == null) return;
        addWildcardPolicyRules(rules, patterns, action, PermissionEvaluationService::mapToolToPermission);
        addSpecificPolicyRules(rules, patterns, action, PermissionEvaluationService::mapToolToPermission);
    }

    /**
     * skills/a2ui 策略 → 独立权限域，避免 allow:["*"] 污染内置工具评估。
     */
    public void addDomainPolicyRules(List<Rule> rules, String permission, List<String> patterns, String action) {
        if (patterns == null) return;
        addWildcardPolicyRules(rules, patterns, action, ignored -> permission);
        addSpecificPolicyRules(rules, patterns, action, ignored -> permission);
    }

    private void addPolicyRule(List<Rule> rules, String pattern, String action,
                               java.util.function.Function<String, String> permissionFor) {
        rules.add(new Rule(permissionFor.apply(pattern), "*", action));
    }

    /**
     * 构建 MCP 权限规则 — 仅 deny/ask（默认 allow）。
     */
    public void addDenyAskMcpPolicyRules(List<Rule> rules, McpPolicy mcpPolicy) {
        addDomainPolicyRules(rules, "mcp", mcpPolicy.getDeny(), "deny");
        addDomainPolicyRules(rules, "mcp", mcpPolicy.getAsk(), "ask");
    }
}
