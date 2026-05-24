package com.winning.ihs.agentrt.base.service;

import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.agents.McpPolicy;
import com.winning.ihs.agentrt.core.permiss.Rule;
import com.winning.ihs.agentrt.core.permiss.Ruleset;
import com.winning.ihs.agentrt.tools.base.ContextHolder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * 代理级别 Ruleset 构建器 — 从当前 agent 的 tools/skills/mcp/a2ui 策略构建权限规则集。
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

        AgentInfo agent = AgentService.INSTANCE != null ? AgentService.INSTANCE.getAgent(agentName) : null;
        if (agent == null) {
            log.debug("Agent {} not found, skip agent-level rules", agentName);
            return new Ruleset();
        }

        List<Rule> rules = new ArrayList<>();

        if (agent.getTools() != null) {
            addPolicyRules(rules, agent.getTools().getAllow(), "allow");
            addPolicyRules(rules, agent.getTools().getDeny(), "deny");
            addPolicyRules(rules, agent.getTools().getAsk(), "ask");
        }

        if (agent.getSkills() != null) {
            addPolicyRules(rules, agent.getSkills().getAllow(), "allow");
            addPolicyRules(rules, agent.getSkills().getDeny(), "deny");
            addPolicyRules(rules, agent.getSkills().getAsk(), "ask");
        }

        if (agent.getMcp() != null) {
            addMcpPolicyRules(rules, agent.getMcp());
        }

        if (agent.getA2ui() != null) {
            addPolicyRules(rules, agent.getA2ui().getAllow(), "allow");
            addPolicyRules(rules, agent.getA2ui().getDeny(), "deny");
            addPolicyRules(rules, agent.getA2ui().getAsk(), "ask");
        }

        if (!rules.isEmpty()) {
            log.debug("Agent {} contributes {} policy rules to permission evaluation", agentName, rules.size());
        }
        return new Ruleset(rules);
    }

    /**
     * 将 allow/deny/ask 列表转换为权限规则。
     */
    public void addPolicyRules(List<Rule> rules, List<String> patterns, String action) {
        if (patterns == null) return;
        for (String pattern : patterns) {
            String permission = PermissionEvaluationService.INSTANCE.mapToolToPermission(pattern);
            rules.add(new Rule(permission, "*", action));
        }
    }

    /**
     * 构建 MCP 权限规则 — 将 server→tool 映射展开为权限规则。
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