package com.winning.ihs.agentrt.tools.mcp;

import com.winning.ihs.agentrt.core.mcpsdk.McpToolInfo;
import com.winning.ihs.agentrt.find.engine.SearchDocument;

import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Golden dataset ↔ McpToolInfo 转换 */
public final class McpGoldenBridge {

    private McpGoldenBridge() {}

    public static McpToolInfo toMcpToolInfo(SearchDocument doc) {
        Map<String, String> f = doc.getFields();
        String id = doc.getId();
        String name = f.getOrDefault("name", id);
        String clientName = parseClientName(id, f);
        String description = f.getOrDefault("description", doc.getText());
        Map<String, Object> schema = schemaFromField(f.get("schema"));
        return new McpToolInfo(id, name, clientName, description, schema);
    }

    public static List<McpToolInfo> toMcpToolInfos(List<SearchDocument> docs) {
        return docs.stream().map(McpGoldenBridge::toMcpToolInfo).toList();
    }

    private static String parseClientName(String id, Map<String, String> fields) {
        if (fields.containsKey("clientName") && !fields.get("clientName").isBlank()) {
            return fields.get("clientName");
        }
        if (id != null && id.startsWith("mcp:")) {
            String rest = id.substring(4);
            int slash = rest.indexOf('/');
            if (slash > 0) {
                return rest.substring(0, slash);
            }
        }
        return "default";
    }

    private static Map<String, Object> schemaFromField(String schemaField) {
        if (schemaField == null || schemaField.isBlank()) {
            return null;
        }
        Map<String, Object> props = new LinkedHashMap<>();
        for (String token : schemaField.split("\\s+")) {
            if (!token.isBlank()) {
                props.put(token, Map.of("description", token));
            }
        }
        if (props.isEmpty()) {
            return null;
        }
        Map<String, Object> schema = new HashMap<>();
        schema.put("properties", props);
        return schema;
    }
}
