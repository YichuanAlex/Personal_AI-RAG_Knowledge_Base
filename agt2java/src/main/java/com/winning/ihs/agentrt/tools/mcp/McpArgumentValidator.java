package com.winning.ihs.agentrt.tools.mcp;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.mcpsdk.McpToolInfo;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** mcp_call 本地参数校验 — required 字段与 schema properties 对齐。 */
final class McpArgumentValidator {

    private McpArgumentValidator() {
    }

    static String validate(McpToolInfo tool, Map<String, Object> args) {
        if (tool == null) {
            return null;
        }
        Map<String, Object> schema = tool.inputSchema();
        if (schema == null || schema.isEmpty()) {
            return null;
        }
        boolean zh = AgentRTProp.INSTANCE.isZh();
        Map<String, Object> properties = properties(schema);
        List<String> required = extractRequired(schema);

        if (!properties.isEmpty() && args != null && !args.isEmpty()) {
            List<String> unknown = new ArrayList<>();
            for (String key : args.keySet()) {
                if (!properties.containsKey(key)) {
                    unknown.add(key);
                }
            }
            if (!unknown.isEmpty()) {
                return formatUnknownKeys(tool.key(), unknown, properties.keySet(), zh);
            }
        }

        if (!required.isEmpty()) {
            List<String> missing = new ArrayList<>();
            for (String field : required) {
                if (isMissing(args, field)) {
                    missing.add(field);
                }
            }
            if (!missing.isEmpty()) {
                return formatMissingRequired(tool.key(), missing, properties, zh);
            }
        }
        return null;
    }

    private static boolean isMissing(Map<String, Object> args, String field) {
        if (args == null || !args.containsKey(field)) {
            return true;
        }
        Object value = args.get(field);
        if (value == null) {
            return true;
        }
        if (value instanceof String s) {
            return s.isBlank();
        }
        return false;
    }

    @SuppressWarnings("unchecked")
    private static List<String> extractRequired(Map<String, Object> schema) {
        Object raw = schema.get("required");
        if (!(raw instanceof List<?> list)) {
            return List.of();
        }
        List<String> required = new ArrayList<>();
        for (Object item : list) {
            if (item != null && !String.valueOf(item).isBlank()) {
                required.add(String.valueOf(item));
            }
        }
        return List.copyOf(required);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> properties(Map<String, Object> schema) {
        Object raw = schema.get("properties");
        if (!(raw instanceof Map<?, ?> map)) {
            return Map.of();
        }
        Map<String, Object> properties = new java.util.LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            if (entry.getKey() != null) {
                properties.put(String.valueOf(entry.getKey()), entry.getValue());
            }
        }
        return properties;
    }

    private static String formatUnknownKeys(
            String toolKey, List<String> unknown, Set<String> allowed, boolean zh) {
        Set<String> allowedSorted = new LinkedHashSet<>(allowed);
        if (zh) {
            return "Error: mcp_call 参数名无效。tool_key=" + toolKey
                    + " 不接受的字段: " + unknown
                    + "。请按 mcp_help 使用以下字段: " + allowedSorted + "。";
        }
        return "Error: Invalid argument keys for " + toolKey + ": " + unknown
                + ". Use only schema fields from mcp_help: " + allowedSorted + ".";
    }

    @SuppressWarnings("unchecked")
    private static String formatMissingRequired(
            String toolKey, List<String> missing, Map<String, Object> properties, boolean zh) {
        List<String> hints = new ArrayList<>();
        for (String field : missing) {
            Object prop = properties.get(field);
            if (prop instanceof Map<?, ?> map && map.get("description") != null) {
                hints.add(field + "(" + map.get("description") + ")");
            } else {
                hints.add(field);
            }
        }
        if (zh) {
            return "Error: mcp_call 缺少必填参数。tool_key=" + toolKey
                    + " 需要: " + hints + "。请先 mcp_help 查看 exampleArguments。";
        }
        return "Error: mcp_call missing required arguments for " + toolKey
                + ": " + hints + ". Run mcp_help for exampleArguments.";
    }
}
