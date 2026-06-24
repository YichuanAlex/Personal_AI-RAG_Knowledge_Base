package com.winning.ihs.agentrt.asset.policy;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** MCP 策略 YAML 解析 — 支持 server 列表；兼容旧版 server→tools 映射（仅取 server 名）。 */
public final class McpPolicyParser {

    private McpPolicyParser() {
    }

    public static McpPolicy parse(Map<?, ?> map) {
        if (map == null || map.isEmpty()) {
            return McpPolicy.builder().build();
        }
        McpPolicy policy = McpPolicy.builder().build();
        policy.setAllow(parseServerList(map.get("allow")));
        policy.setDeny(parseServerList(map.get("deny")));
        policy.setAsk(parseServerList(map.get("ask")));
        return policy;
    }

    static List<String> parseServerList(Object raw) {
        if (raw == null) {
            return null;
        }
        if (raw instanceof List<?> list) {
            if (list.isEmpty()) {
                return List.of();
            }
            return list.stream().map(String::valueOf).map(String::trim).filter(s -> !s.isEmpty()).toList();
        }
        if (raw instanceof Map<?, ?> legacy) {
            // 旧格式 allow: { server: ["*"] } — 仅保留 server 名，忽略工具级条目
            List<String> servers = new ArrayList<>();
            for (Object key : legacy.keySet()) {
                if (key == null) {
                    continue;
                }
                String server = String.valueOf(key).trim();
                if (!server.isEmpty()) {
                    servers.add(server);
                }
            }
            return servers.isEmpty() ? List.of() : servers;
        }
        return null;
    }
}
