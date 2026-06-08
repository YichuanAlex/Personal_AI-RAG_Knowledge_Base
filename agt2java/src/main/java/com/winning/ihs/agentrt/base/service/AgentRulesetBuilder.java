package com.winning.ihs.agentrt.base.service;

import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.agents.AgentResourceAllow;
import com.winning.ihs.agentrt.core.agents.McpPolicy;
import com.winning.ihs.agentrt.core.permiss.Rule;
import com.winning.ihs.agentrt.core.permiss.Ruleset;
import com.winning.ihs.agentrt.tools.base.ContextHolder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.*;

/**
    * 代理级别 Ruleset 构建器 — 从当前 agent 的 tools/skills/mcp/a2ui 策略构建权限规则集
 */
@Service
public class AgentRulesetBuilder {

    /** Spring 构造后设置静态实例 */
    public AgentRulesetBuilder() { INSTANCE = this; }
    /** 全局静态实例 */
    public static volatile AgentRulesetBuilder INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(AgentRulesetBuilder.class);

    /**
        * 从当前 agent 的 tools/skills/mcp/a2ui 策略构建权限规则集
     */
    public Ruleset buildAgentRuleset() {
        String agentName = ContextHolder.getAgentName();
        if (agentName == null) {
            log.debug("No agent context in ToolContextHolder, skip agent-level rules");
            return new Ruleset();
        }

        AgentInfo agent = AgentService.INSTANCE != null ? AgentService.INSTANCE.getAgent(agentName) : null;
        if (agent == null) {
            log.debug("Agent {} not found, skip agent-level rules", agentName);
            return new Ruleset();
        }

        List<Rule> rules = new ArrayList<>();

        if (agent.getTools() != null) {
            addToolPolicyRuleset(rules, agent.getTools());
        }

        if (agent.getSkills() != null) {
            addDomainPolicyRuleset(rules, "skills",
                    agent.getSkills().getAllow(), agent.getSkills().getDeny(), agent.getSkills().getAsk());
        }

        if (agent.getMcp() != null) {
            addMcpPolicyRules(rules, agent.getMcp());
        }

        if (agent.getA2ui() != null) {
            addDomainPolicyRuleset(rules, "a2ui",
                    agent.getA2ui().getAllow(), agent.getA2ui().getDeny(), agent.getA2ui().getAsk());
        }

        // MCP 发现桥：除 plan 外始终 allow（置于末尾，last-match-wins 覆盖通配 deny）
        if (!"plan".equalsIgnoreCase(agent.getName())) {
            for (String bridge : AgentResourceAllow.MCP_BUILTIN_BRIDGE_TOOLS) {
                rules.add(new Rule(PermissionEvaluationService.mapToolToPermission(bridge), "*", "allow"));
            }
            for (String bridge : AgentResourceAllow.CLI_BUILTIN_BRIDGE_TOOLS) {
                rules.add(new Rule(PermissionEvaluationService.mapToolToPermission(bridge), "*", "allow"));
            }
        }

        if (!rules.isEmpty()) {
            log.debug("Agent {} contributes {} policy rules to permission evaluation", agentName, rules.size());
        }
        return new Ruleset(rules);
    }

    private void addToolPolicyRuleset(List<Rule> rules, com.winning.ihs.agentrt.core.agents.ToolsPolicy policy) {
        java.util.function.Function<String, String> permissionFor = PermissionEvaluationService::mapToolToPermission;
        addWildcardPolicyRules(rules, policy.getAllow(), "allow", permissionFor);
        addWildcardPolicyRules(rules, policy.getDeny(), "deny", permissionFor);
        // tools.ask:["*"] 若写成 Rule("*","*","ask") 会让 list/read 等全部进入 ASK；
        // 通配 ask 由 PermissionGate + AgentResourceAllow 处理，此处只展开具体工具名
        addSpecificPolicyRules(rules, policy.getAllow(), "allow", permissionFor);
        addSpecificPolicyRules(rules, policy.getDeny(), "deny", permissionFor);
        addSpecificPolicyRules(rules, policy.getAsk(), "ask", permissionFor);
    }

    private void addDomainPolicyRuleset(List<Rule> rules, String permission,
                                        List<String> allow, List<String> deny, List<String> ask) {
        addPolicyRuleset(rules, allow, deny, ask, ignored -> permission);
    }

    /**
        * last-match-wins：通配符 deny/allow 在前，具体条目在后（与 AgentTest.buildRulesetFromAgent 一致）
     */
    private void addPolicyRuleset(List<Rule> rules, List<String> allow, List<String> deny, List<String> ask,
                                    java.util.function.Function<String, String> permissionFor) {
        addWildcardPolicyRules(rules, allow, "allow", permissionFor);
        addWildcardPolicyRules(rules, deny, "deny", permissionFor);
        addWildcardPolicyRules(rules, ask, "ask", permissionFor);
        addSpecificPolicyRules(rules, allow, "allow", permissionFor);
        addSpecificPolicyRules(rules, deny, "deny", permissionFor);
        addSpecificPolicyRules(rules, ask, "ask", permissionFor);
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
        * 内置工具策略 → 权限域规则（list/read 等映射到 read 域）
     */
    public void addToolPolicyRules(List<Rule> rules, List<String> patterns, String action) {
        addPolicyRules(rules, patterns, action, PermissionEvaluationService::mapToolToPermission);
    }

    /**
        * skills/a2ui 策略 → 独立权限域，避免 allow:["*"] 污染内置工具评估
     */
    public void addDomainPolicyRules(List<Rule> rules, String permission, List<String> patterns, String action) {
        addPolicyRules(rules, patterns, action, ignored -> permission);
    }

    /**
        * 将 allow/deny/ask 列表转换为权限规则（wildcard 先于 specific）
     */
    public void addPolicyRules(List<Rule> rules, List<String> patterns, String action,
                               java.util.function.Function<String, String> permissionFor) {
        addWildcardPolicyRules(rules, patterns, action, permissionFor);
        addSpecificPolicyRules(rules, patterns, action, permissionFor);
    }

    private void addPolicyRule(List<Rule> rules, String pattern, String action,
                               java.util.function.Function<String, String> permissionFor) {
        rules.add(new Rule(permissionFor.apply(pattern), "*", action));
    }

    /**
        * 构建 MCP 权限规则 — 将 server→tool 映射展开为权限规则
     */
    public void addMcpPolicyRules(List<Rule> rules, McpPolicy mcpPolicy) {
        if (mcpPolicy.getAllow() != null) {
            for (Map.Entry<String, List<String>> entry : mcpPolicy.getAllow().entrySet()) {
                String server = entry.getKey();
                for (String tool : entry.getValue()) {
                    rules.add(new Rule(server + "_" + tool, "*", "allow"));
                }
            }
        }
        if (mcpPolicy.getDeny() != null) {
            for (Map.Entry<String, List<String>> entry : mcpPolicy.getDeny().entrySet()) {
                String server = entry.getKey();
                for (String tool : entry.getValue()) {
                    rules.add(new Rule(server + "_" + tool, "*", "deny"));
                }
            }
        }
        if (mcpPolicy.getAsk() != null) {
            for (Map.Entry<String, List<String>> entry : mcpPolicy.getAsk().entrySet()) {
                String server = entry.getKey();
                for (String tool : entry.getValue()) {
                    rules.add(new Rule(server + "_" + tool, "*", "ask"));
                }
            }
        }
    }
}