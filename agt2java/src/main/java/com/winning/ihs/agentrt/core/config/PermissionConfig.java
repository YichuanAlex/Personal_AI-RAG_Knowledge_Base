package com.winning.ihs.agentrt.core.config;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 动态权限配置 — 1:1 镜像 TS ConfigPermission.Permission。
 *
 * rules 的 value 可能是:
 * - String: 简单动作值（如 "allow"/"deny"/"ask"），表示该域全部通配
 * - Map<String,String>: pattern → action 映射（如 {"*": "allow", "rm": "deny"})
 *
 * YAML 中的 action-sets 格式（{allow: [...], deny: [...], ask: [...]}）
 * 会在 loadFromYaml() 中自动 normalize 为 pattern→action 格式。
 */
public class PermissionConfig {
    /** 动态权限规则 — key 为权限域(如 bash/edit/ext_dir)，value 为 String 或 Map<String,String> */
    private Map<String, Object> rules = new LinkedHashMap<>();

    public Map<String, Object> getRules() { return rules; }

    /** 按 domain 获取简单动作值（仅当 value 为 String 时有效） */
    public String getAction(String domain) {
        Object val = rules.get(domain);
        return val instanceof String s ? s : null;
    }

    /** 按 domain 获取 pattern→action 映射（仅当 value 为 Map 时有效） */
    @SuppressWarnings("unchecked")
    public Map<String, String> getPatternMap(String domain) {
        Object val = rules.get(domain);
        if (val instanceof Map<?,?> m) {
            Map<String, String> result = new LinkedHashMap<>();
            for (Map.Entry<?,?> e : m.entrySet()) {
                result.put(String.valueOf(e.getKey()), String.valueOf(e.getValue()));
            }
            return result;
        }
        return null;
    }
}