package com.winning.ihs.agentrt.asset.policy;

import java.util.List;
import java.util.Map;

/** seat.yaml / manifest / avatar.yaml / agent.md 策略段解析。 */
public final class AssetPolicyParser {

    private AssetPolicyParser() {}

    public static ToolsPolicy parseTools(Object raw) {
        if (!(raw instanceof Map<?, ?> map)) {
            return ToolsPolicy.builder().build();
        }
        return parseToolsPolicy(map);
    }

    public static SkillsPolicy parseSkills(Object raw) {
        if (!(raw instanceof Map<?, ?> map)) {
            return SkillsPolicy.builder().build();
        }
        return parseSkillsPolicy(map);
    }

    public static McpPolicy parseMcp(Object raw) {
        if (!(raw instanceof Map<?, ?> map)) {
            return McpPolicy.builder().build();
        }
        return McpPolicyParser.parse(map);
    }

    public static A2uiPolicy parseA2ui(Object raw) {
        if (!(raw instanceof Map<?, ?> map)) {
            return A2uiPolicy.builder().build();
        }
        return parseA2uiPolicy(map);
    }

    public static RestPolicy parseRest(Object raw) {
        if (!(raw instanceof Map<?, ?> map)) {
            return RestPolicy.builder().build();
        }
        return parseRestPolicy(map);
    }

    public static DbPolicy parseDbs(Object raw) {
        if (!(raw instanceof Map<?, ?> map)) {
            return DbPolicy.builder().build();
        }
        return parseDbPolicy(map);
    }

    public static JobPolicy parseJobs(Object raw) {
        if (!(raw instanceof Map<?, ?> map)) {
            return JobPolicy.builder().build();
        }
        return parseJobPolicy(map);
    }

    public static ToolsPolicy parseToolsPolicy(Map<?, ?> map) {
        ToolsPolicy policy = ToolsPolicy.builder().build();
        if (map.get("allow") instanceof List<?> l) policy.setAllow(toStringList(l));
        if (map.get("deny") instanceof List<?> l) policy.setDeny(toStringList(l));
        if (map.get("ask") instanceof List<?> l) policy.setAsk(toStringList(l));
        return policy;
    }

    public static SkillsPolicy parseSkillsPolicy(Map<?, ?> map) {
        SkillsPolicy policy = SkillsPolicy.builder().build();
        if (map.get("allow") instanceof List<?> l) policy.setAllow(toStringList(l));
        if (map.get("deny") instanceof List<?> l) policy.setDeny(toStringList(l));
        if (map.get("ask") instanceof List<?> l) policy.setAsk(toStringList(l));
        return policy;
    }

    public static A2uiPolicy parseA2uiPolicy(Map<?, ?> map) {
        A2uiPolicy policy = A2uiPolicy.builder().build();
        if (map.get("allow") instanceof List<?> l) policy.setAllow(toStringList(l));
        if (map.get("deny") instanceof List<?> l) policy.setDeny(toStringList(l));
        if (map.get("ask") instanceof List<?> l) policy.setAsk(toStringList(l));
        return policy;
    }

    public static RestPolicy parseRestPolicy(Map<?, ?> map) {
        RestPolicy policy = RestPolicy.builder().build();
        if (map.get("allow") instanceof List<?> l) policy.setAllow(toStringList(l));
        if (map.get("deny") instanceof List<?> l) policy.setDeny(toStringList(l));
        if (map.get("ask") instanceof List<?> l) policy.setAsk(toStringList(l));
        return policy;
    }

    public static DbPolicy parseDbPolicy(Map<?, ?> map) {
        DbPolicy policy = DbPolicy.builder().build();
        if (map.get("allow") instanceof List<?> l) policy.setAllow(toStringList(l));
        if (map.get("deny") instanceof List<?> l) policy.setDeny(toStringList(l));
        if (map.get("ask") instanceof List<?> l) policy.setAsk(toStringList(l));
        return policy;
    }

    public static JobPolicy parseJobPolicy(Map<?, ?> map) {
        JobPolicy policy = JobPolicy.builder().build();
        if (map.get("allow") instanceof List<?> l) policy.setAllow(toStringList(l));
        if (map.get("deny") instanceof List<?> l) policy.setDeny(toStringList(l));
        if (map.get("ask") instanceof List<?> l) policy.setAsk(toStringList(l));
        return policy;
    }

    private static List<String> toStringList(List<?> list) {
        return list.stream().map(String::valueOf).toList();
    }
}
