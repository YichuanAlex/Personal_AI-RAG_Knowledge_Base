package com.winning.ihs.agentrt.core.permiss;

import com.winning.ihs.agentrt.core.permiss.Rule;
import com.winning.ihs.agentrt.core.permiss.Ruleset;
import com.winning.ihs.agentrt.core.config.AgentRTProp;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 权限规则集构建与合并 — 对应 TS 端 permiss/PermissRules.ts。
 *
 * TS PermissionRules 构建和合并权限规则集：
 * - fromConfig(permission) -> Ruleset：从配置构建规则集
 * - merge(...rulesets) -> combined Ruleset：合并多个规则集
 * - expand(pattern) -> resolved path pattern：展开路径模式
 *
 * Java 适配：纯静态方法，不使用 DI，不使用 Spring 注解。
 */
public class PermissRules {

    /**
     * Expand path patterns with ~/ and $HOME/ -- mirrors TS PermissionRules.expand().
     * In Java, resolves to user home directory.
     */
    public static String expand(String pattern) {
        if (pattern.startsWith("~/")) return System.getProperty("user.home") + pattern.substring(1);
        if (pattern.equals("~")) return System.getProperty("user.home");
        if (pattern.startsWith("$HOME/") || pattern.equals("$HOME")) {
            String rest = pattern.startsWith("$HOME/") ? pattern.substring(5) : "";
            return System.getProperty("user.home") + rest;
        }
        return pattern;
    }

    /**
     * Build ruleset from AgentRTProperties -- 1:1 镜像 TS PermissionRules.fromConfig()。
     *
     * 动态遍历 permission 配置的所有条目:
     * - String 值 → 通配规则 {permission: key, pattern: "*", action: value}
     * - Map 值 → 展开每个 pattern→action 对
     */
    public static Ruleset fromConfig(AgentRTProp properties) {
        Map<String, Object> permRules = properties.getPermission().getRules();
        List<Rule> rules = new ArrayList<>();

        for (Map.Entry<String, Object> entry : permRules.entrySet()) {
            String permission = entry.getKey();
            Object value = entry.getValue();

            if (value instanceof String action) {
                // 格式: bash: "allow" → 通配规则
                rules.add(new Rule(permission, "*", action));
            } else if (value instanceof Map<?,?> patternMap) {
                // 格式: bash: {"*": "allow", "rm": "deny"} → 展开每个 pattern→action
                for (Map.Entry<?,?> pe : patternMap.entrySet()) {
                    String pattern = expand(String.valueOf(pe.getKey()));
                    String action = String.valueOf(pe.getValue());
                    rules.add(new Rule(permission, pattern, action));
                }
            }
        }

        return new Ruleset(rules);
    }

    /**
     * Merge multiple rulesets into one -- mirrors TS PermissionRules.merge().
     * Order matters: latter rulesets override earlier ones.
     */
    public static Ruleset merge(Ruleset... rulesets) {
        List<Rule> merged = new ArrayList<>();
        for (Ruleset rs : rulesets) {
            if (rs != null && rs.getRules() != null) {
                merged.addAll(rs.getRules());
            }
        }
        return new Ruleset(merged);
    }

    }