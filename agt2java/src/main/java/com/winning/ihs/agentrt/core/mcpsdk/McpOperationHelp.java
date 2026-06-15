package com.winning.ihs.agentrt.core.mcpsdk;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 从 McpToolInfo 生成 mcp_help 文本 */
public final class McpOperationHelp {

    private McpOperationHelp() {}

    public static Map<String, Object> buildHelp(McpToolInfo tool) {
        Map<String, Object> help = new LinkedHashMap<>();
        help.put("tool_key", tool.key());
        help.put("server", tool.clientName());
        help.put("tool", tool.originalName());
        if (tool.description() != null && !tool.description().isBlank()) {
            help.put("description", tool.description());
        }
        Map<String, Object> schema = tool.inputSchema() != null ? tool.inputSchema() : Map.of();
        help.put("inputSchema", schema);
        List<String> required = extractRequired(schema);
        if (!required.isEmpty()) {
            help.put("required", required);
        }
        help.put("argumentsHint", argumentsHint(schema, required));
        Map<String, Object> example = exampleArguments(schema, required);
        if (!example.isEmpty()) {
            help.put("exampleArguments", example);
        }
        help.put("invokeHint", "mcp_call(tool_key=\"" + tool.key() + "\", arguments=\"{...}\")");
        return help;
    }

    public static String formatText(McpToolInfo tool) {
        Map<String, Object> help = buildHelp(tool);
        StringBuilder sb = new StringBuilder();
        sb.append("tool_key: ").append(help.get("tool_key")).append('\n');
        sb.append("server: ").append(help.get("server")).append('\n');
        sb.append("tool: ").append(help.get("tool")).append('\n');
        if (help.get("description") != null && !String.valueOf(help.get("description")).isBlank()) {
            sb.append("description: ").append(help.get("description")).append('\n');
        }
        if (help.containsKey("required")) {
            sb.append("required: ").append(help.get("required")).append('\n');
        }
        sb.append("argumentsHint: ").append(help.get("argumentsHint")).append('\n');
        if (help.containsKey("exampleArguments")) {
            sb.append("exampleArguments: ").append(help.get("exampleArguments")).append('\n');
        }
        sb.append("invokeHint: ").append(help.get("invokeHint")).append('\n');
        return sb.toString();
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
    private static String argumentsHint(Map<String, Object> schema, List<String> required) {
        Map<String, Object> properties = properties(schema);
        if (properties.isEmpty()) {
            return "JSON object string for mcp_call arguments. No parameters required — use \"{}\".";
        }
        StringBuilder sb = new StringBuilder("JSON object for mcp_call arguments. ");
        if (!required.isEmpty()) {
            sb.append("Required keys: ").append(required).append(". ");
        }
        List<String> optional = new ArrayList<>();
        for (String name : properties.keySet()) {
            if (!required.contains(name)) {
                optional.add(name);
            }
        }
        if (!optional.isEmpty()) {
            sb.append("Optional keys: ").append(optional).append(". ");
        }
        sb.append("Pass as JSON string to mcp_call.");
        return sb.toString().trim();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> exampleArguments(Map<String, Object> schema, List<String> required) {
        Map<String, Object> properties = properties(schema);
        if (properties.isEmpty()) {
            return Map.of();
        }
        Map<String, Object> example = new LinkedHashMap<>();
        List<String> names = new ArrayList<>(required);
        for (String name : properties.keySet()) {
            if (!names.contains(name)) {
                names.add(name);
            }
        }
        for (String name : names) {
            Object prop = properties.get(name);
            example.put(name, exampleValue(prop));
        }
        return example;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> properties(Map<String, Object> schema) {
        Object raw = schema.get("properties");
        if (!(raw instanceof Map<?, ?> map)) {
            return Map.of();
        }
        Map<String, Object> properties = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            if (entry.getKey() != null) {
                properties.put(String.valueOf(entry.getKey()), entry.getValue());
            }
        }
        return properties;
    }

    @SuppressWarnings("unchecked")
    private static Object exampleValue(Object propSchema) {
        if (!(propSchema instanceof Map<?, ?> map)) {
            return "value";
        }
        String type = map.get("type") != null ? String.valueOf(map.get("type")).toLowerCase() : "string";
        return switch (type) {
            case "integer", "number" -> 1;
            case "boolean" -> true;
            case "array" -> List.of();
            case "object" -> Map.of("field", "value");
            default -> "value";
        };
    }
}
