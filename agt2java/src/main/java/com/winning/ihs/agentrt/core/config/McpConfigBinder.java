package com.winning.ihs.agentrt.core.config;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
    * MCP 配置绑定器
    * 从 YamlBinder 提取
 */
class McpConfigBinder {

    /** 绑定单个 MCP 服务器配置 — 从 YAML 映射解析 type/command/environment/url/headers/enabled/timeout/retry */
    static void bindMcpConfig(McpConfig mc, Map<String, Object> m) {
        if (m.get("type") instanceof String s) mc.setType(s);
        if (m.get("command") instanceof List l) {
            List<String> cmd = new ArrayList<>();
            for (Object o : l) cmd.add(String.valueOf(o));
            mc.setCommand(cmd);
        }
        if (m.get("environment") instanceof Map env) mc.setEnvironment(env);
        if (m.get("url") instanceof String s) mc.setUrl(s);
        if (m.get("headers") instanceof Map<?, ?> h) {
            Map<String, String> headers = new LinkedHashMap<>();
            h.forEach((k, v) -> headers.put(String.valueOf(k), String.valueOf(v)));
            mc.setHeaders(headers);
        }
        if (m.get("enabled") instanceof Boolean b) mc.setEnabled(b);
        if (m.get("timeout") instanceof Number n) mc.setTimeout(n.intValue());
        if (m.get("retry") instanceof Map retryMap) {
            McpConfig.McpRetryConfig rc = new McpConfig.McpRetryConfig();
            if (retryMap.get("enabled") instanceof Boolean b) rc.setEnabled(b);
            if (retryMap.get("maxAttempts") instanceof Number n) rc.setMaxAttempts(n.intValue());
            if (retryMap.get("initialDelayMs") instanceof Number n) rc.setInitialDelayMs(n.longValue());
            if (retryMap.get("multiplier") instanceof Number n) rc.setMultiplier(n.doubleValue());
            if (retryMap.get("maxDelayMs") instanceof Number n) rc.setMaxDelayMs(n.longValue());
            mc.setRetry(rc);
        }
    }

    /** 绑定所有 MCP 服务器配置 — 从 YAML 的 mcp 映射中逐个解析每个 MCP 配置 */
    @SuppressWarnings("unchecked")
    static void bindMcpConfigs(AgentRTProp props, Map<String, Object> root) {
        Map<String, Object> mcpMap = (Map<String, Object>) root.get("mcp");
        if (mcpMap == null) return;
        for (Map.Entry<String, Object> entry : mcpMap.entrySet()) {
            if (entry.getValue() instanceof Map m) {
                McpConfig mc = new McpConfig();
                bindMcpConfig(mc, (Map<String, Object>) m);
                props.getMcp().put(entry.getKey(), mc);
            }
        }
    }
}