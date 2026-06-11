package com.winning.ihs.agentrt.core.permiss;

import java.util.Objects;

/**
 * 单条权限规则 — 对应 TS 端 PermissionSchemas.Rule。
 * permission：域/工具名称，pattern：通配符模式，action：allow/deny/ask。
 */
public class Rule {
    private String permission;  // 权限域/工具名称
    private String pattern;     // 通配符匹配模式
    private String action;      // 动作类型："allow"、"deny"、"ask"

    public Rule() {}

    public Rule(String permission, String pattern, String action) {
        this.permission = permission;
        this.pattern = pattern;
        this.action = action;
    }

    public String getPermission() { return permission; }
    public void setPermission(String permission) { this.permission = permission; }

    public String getPattern() { return pattern; }
    public void setPattern(String pattern) { this.pattern = pattern; }

    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }

    @Override
    public String toString() {
        return "Rule{permission='" + permission + "', pattern='" + pattern + "', action='" + action + "'}";
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Rule rule = (Rule) o;
        return Objects.equals(permission, rule.permission)
                && Objects.equals(pattern, rule.pattern)
                && Objects.equals(action, rule.action);
    }

    @Override
    public int hashCode() {
        return Objects.hash(permission, pattern, action);
    }
}