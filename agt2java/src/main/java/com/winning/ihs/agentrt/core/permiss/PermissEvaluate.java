package com.winning.ihs.agentrt.core.permiss;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.permiss.Rule;
import com.winning.ihs.agentrt.core.permiss.Ruleset;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 权限规则求值与禁用工具计算 — 对应 TS 端 permiss/PermissEvaluate.ts。
 *
 * TS PermissionEvaluate 实现：
 * - evaluate(permission, pattern, ...rulesets) -> 最后匹配的 Rule，无匹配 -> ask
 * - disabled(tools, ruleset) -> 禁用的工具名称集合
 *
 * Java 适配：纯静态方法，不使用 DI，不使用 Spring 注解。
 */
public class PermissEvaluate {

    private static final Logger log = LoggerFactory.getLogger(PermissEvaluate.class);

    /** Tools that map to "edit" permission -- mirrors TS PermissionEvaluate.EDIT_TOOLS */
    private static final List<String> EDIT_TOOLS = List.of("edit", "write", "patch", "multiedit");

    /**
     * Evaluate permission+pattern against merged rulesets -- mirrors TS PermissionEvaluate.evaluate().
     * Returns last matching Rule, or default "allow" rule if no match.
     */
    public static Rule evaluate(String permission, String pattern, Ruleset... rulesets) {
        Ruleset merged = PermissRules.merge(rulesets);
        log.info("evaluate", Map.of("permission", permission, "pattern", pattern, "ruleset", merged.getRules()));

        Rule match = null;
        for (Rule rule : merged.getRules()) {
            if (WildcardMatch.matches(permission, rule.getPermission()) && WildcardMatch.matches(pattern, rule.getPattern())) {
                match = rule;
            }
        }

        if (match != null) {
            return match;
        }

        // Default: allow if no explicit match（智能体仅配置 deny/ask）
        Rule defaultRule = new Rule();
        defaultRule.setAction("allow");
        defaultRule.setPermission(permission);
        defaultRule.setPattern("*");
        return defaultRule;
    }

    /**
     * Return set of disabled tool names -- mirrors TS PermissionEvaluate.disabled().
     * A tool is disabled when pattern="*" and action="deny" for that permission.
     */
    public static Set<String> disabled(List<String> tools, Ruleset ruleset) {
        Set<String> result = new HashSet<>();
        for (String tool : tools) {
            String perm = EDIT_TOOLS.contains(tool) ? "edit" : tool;
            Rule lastMatch = null;
            for (Rule rule : ruleset.getRules()) {
                if (WildcardMatch.matches(perm, rule.getPermission())) {
                    lastMatch = rule;
                }
            }
            if (lastMatch != null && "*".equals(lastMatch.getPattern()) && "deny".equals(lastMatch.getAction())) {
                result.add(tool);
            }
        }
        return result;
    }

    // ===== WildcardMatch inner utility -- mirrors TS Wildcard.match =====

    /**
     * Simple wildcard matching utility.
     * Supports: "*" (match all), "prefix*" (match prefix with wildcard suffix), exact match.
     */
    static class WildcardMatch {
        /**
         * Match a value against a pattern with wildcard support.
         * "*" matches everything, "prefix*" matches values starting with prefix.
         */
        static boolean matches(String value, String pattern) {
            if (pattern.equals("*")) return true;
            if (pattern.endsWith("*")) {
                String prefix = pattern.substring(0, pattern.length() - 1);
                return value.startsWith(prefix);
            }
            return pattern.equals(value);
        }
    }
}