package com.winning.ihs.agentrt.base.action;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.winning.ihs.agentrt.core.agents.A2uiPolicy;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.agents.McpPolicy;
import com.winning.ihs.agentrt.core.agents.SkillsPolicy;
import com.winning.ihs.agentrt.core.agents.ToolsPolicy;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.permiss.Permiss;
import com.winning.ihs.agentrt.core.permiss.Rule;
import com.winning.ihs.agentrt.core.permiss.Ruleset;

/**
    * Policy 对象 JSON 序列化工具类 — 从 RootController 拆分
    * 将 AgentInfo 中的 ToolsPolicy / SkillsPolicy / A2uiPolicy / McpPolicy
    * 及 permission ruleset 转换为前端友好的 Map 结构
 */
public final class PolicyJsonSerializer {

    private PolicyJsonSerializer() {
        // 工具类，禁止实例化
    }

    /**
        * 将 ToolsPolicy 转为前端友好的 Map（allow/deny/ask 列表）
     */
    public static Map<String, Object> policyToMap(ToolsPolicy p) {
        if (p == null) return null;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("allow", p.getAllow());
        m.put("deny", p.getDeny());
        m.put("ask", p.getAsk());
        return m;
    }

    /**
        * 将 SkillsPolicy 转为前端友好的 Map（allow/deny/ask 列表）
     */
    public static Map<String, Object> policyToMap(SkillsPolicy p) {
        if (p == null) return null;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("allow", p.getAllow());
        m.put("deny", p.getDeny());
        m.put("ask", p.getAsk());
        return m;
    }

    /**
        * 将 A2uiPolicy 转为前端友好的 Map（allow/deny/ask 列表）
     */
    public static Map<String, Object> policyToMap(A2uiPolicy p) {
        if (p == null) return null;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("allow", p.getAllow());
        m.put("deny", p.getDeny());
        m.put("ask", p.getAsk());
        return m;
    }

    /**
        * 将 McpPolicy 转为前端友好的 Map（allow/deny/ask 列表）
     */
    public static Map<String, Object> mcpPolicyToMap(McpPolicy p) {
        if (p == null) return null;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("allow", p.getAllow());
        m.put("deny", p.getDeny());
        m.put("ask", p.getAsk());
        return m;
    }

    /**
        * 将 Agent 的全部权限规则合并为前端友好的列表
        * 合并全局配置规则 + Agent 的 tools/skills/a2ui/mcp 策略规则
     */
    public static List<Map<String, Object>> permissionToList(AgentInfo a) {
        Ruleset globalRules = Permiss.fromConfig(AgentRTProp.INSTANCE);
        List<Map<String, Object>> result = new ArrayList<>();
        for (Rule r : globalRules.getRules()) {
            Map<String, Object> ruleMap = new LinkedHashMap<>();
            ruleMap.put("permission", r.getPermission());
            ruleMap.put("pattern", r.getPattern());
            ruleMap.put("action", r.getAction());
            result.add(ruleMap);
        }
        if (a.getTools() != null) {
            addPolicyRules(result, "tools", a.getTools().getAllow(), "allow");
            addPolicyRules(result, "tools", a.getTools().getDeny(), "deny");
            addPolicyRules(result, "tools", a.getTools().getAsk(), "ask");
        }
        if (a.getSkills() != null) {
            addPolicyRules(result, "skills", a.getSkills().getAllow(), "allow");
            addPolicyRules(result, "skills", a.getSkills().getDeny(), "deny");
            addPolicyRules(result, "skills", a.getSkills().getAsk(), "ask");
        }
        if (a.getA2ui() != null) {
            addPolicyRules(result, "a2ui", a.getA2ui().getAllow(), "allow");
            addPolicyRules(result, "a2ui", a.getA2ui().getDeny(), "deny");
            addPolicyRules(result, "a2ui", a.getA2ui().getAsk(), "ask");
        }
        if (a.getMcp() != null) {
            addMcpPolicyRules(result, a.getMcp());
        }
        return result;
    }

    /**
        * 将指定域（tools/skills/a2ui）的策略规则追加到结果列表
     */
    private static void addPolicyRules(List<Map<String, Object>> result, String domain, List<String> patterns, String action) {
        if (patterns == null) return;
        for (String p : patterns) {
            Map<String, Object> ruleMap = new LinkedHashMap<>();
            ruleMap.put("permission", domain);
            ruleMap.put("pattern", p);
            ruleMap.put("action", action);
            result.add(ruleMap);
        }
    }

    /**
        * 将 McpPolicy 的 allow/deny/ask 规则（按 server → tools 映射）追加到结果列表
     */
    private static void addMcpPolicyRules(List<Map<String, Object>> result, McpPolicy mcp) {
        if (mcp.getAllow() != null) {
            for (var entry : mcp.getAllow().entrySet()) {
                for (String tool : entry.getValue()) {
                    Map<String, Object> ruleMap = new LinkedHashMap<>();
                    ruleMap.put("permission", entry.getKey());
                    ruleMap.put("pattern", tool);
                    ruleMap.put("action", "allow");
                    result.add(ruleMap);
                }
            }
        }
        if (mcp.getDeny() != null) {
            for (var entry : mcp.getDeny().entrySet()) {
                for (String tool : entry.getValue()) {
                    Map<String, Object> ruleMap = new LinkedHashMap<>();
                    ruleMap.put("permission", entry.getKey());
                    ruleMap.put("pattern", tool);
                    ruleMap.put("action", "deny");
                    result.add(ruleMap);
                }
            }
        }
        if (mcp.getAsk() != null) {
            for (var entry : mcp.getAsk().entrySet()) {
                for (String tool : entry.getValue()) {
                    Map<String, Object> ruleMap = new LinkedHashMap<>();
                    ruleMap.put("permission", entry.getKey());
                    ruleMap.put("pattern", tool);
                    ruleMap.put("action", "ask");
                    result.add(ruleMap);
                }
            }
        }
    }
}