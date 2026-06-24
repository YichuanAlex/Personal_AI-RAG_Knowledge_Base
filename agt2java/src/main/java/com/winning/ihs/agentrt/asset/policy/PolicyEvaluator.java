package com.winning.ihs.agentrt.asset.policy;

import java.util.List;

/**
 * 统一 allow/deny/ask 求值。
 *
 * <p>未配置 policy 等价 {@code allow: ["*"]}。具体 allow 条目优先于 deny；
 * 通配 {@code *} 与 deny 并存时 deny 生效（兼容 coordinator seat 等场景）。
 */
public final class PolicyEvaluator {

    public enum Action {
        ALLOW, DENY, ASK
    }

    private PolicyEvaluator() {}

    public static Action evaluate(ListPolicy policy, String name) {
        if (policy == null) {
            return Action.ALLOW;
        }
        return evaluate(policy.getAllow(), policy.getDeny(), policy.getAsk(), name);
    }

    public static Action evaluate(List<String> allow, List<String> deny, List<String> ask, String name) {
        if (name == null || name.isBlank()) {
            return Action.DENY;
        }
        List<String> effectiveAllow = normalizeAllow(allow);
        List<String> effectiveDeny = deny != null ? deny : List.of();
        List<String> effectiveAsk = ask != null ? ask : List.of();

        if (hasExplicitAllowList(effectiveAllow)) {
            if (matchesAny(name, effectiveAllow)) {
                return Action.ALLOW;
            }
            if (matchesAny(name, effectiveDeny)) {
                return Action.DENY;
            }
            if (matchesAny(name, effectiveAsk)) {
                return Action.ASK;
            }
            return Action.DENY;
        }

        if (matchesSpecific(name, effectiveAllow)) {
            return Action.ALLOW;
        }
        if (matchesAny(name, effectiveDeny)) {
            return Action.DENY;
        }
        if (matchesAny(name, effectiveAllow)) {
            return Action.ALLOW;
        }
        if (matchesAny(name, effectiveAsk)) {
            return Action.ASK;
        }
        return Action.ALLOW;
    }

    public static boolean isAllowed(ListPolicy policy, String name) {
        return evaluate(policy, name) != Action.DENY;
    }

    public static boolean isCallable(ListPolicy policy, String name) {
        return evaluate(policy, name) == Action.ALLOW;
    }

    private static List<String> normalizeAllow(List<String> allow) {
        if (allow == null || allow.isEmpty()) {
            return List.of("*");
        }
        return allow;
    }

    private static boolean hasExplicitAllowList(List<String> allow) {
        return allow != null && !allow.isEmpty() && !allow.contains("*");
    }

    /** 命中非通配 allow 条目（具体 allow 优先于 deny）。 */
    private static boolean matchesSpecific(String name, List<String> patterns) {
        if (patterns == null) {
            return false;
        }
        for (String pattern : patterns) {
            if (pattern == null || "*".equals(pattern)) {
                continue;
            }
            if (matchesPattern(name, pattern)) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesAny(String name, List<String> patterns) {
        if (patterns == null) {
            return false;
        }
        for (String pattern : patterns) {
            if (matchesPattern(name, pattern)) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesPattern(String name, String pattern) {
        if (pattern == null) {
            return false;
        }
        if ("*".equals(pattern)) {
            return true;
        }
        if (pattern.endsWith("*")) {
            return name.startsWith(pattern.substring(0, pattern.length() - 1));
        }
        return pattern.equals(name);
    }
}
