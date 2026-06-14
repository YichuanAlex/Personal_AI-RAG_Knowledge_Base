package com.winning.ihs.agentrt.tools.mcp;

import com.winning.ihs.agentrt.core.mcpsdk.McpToolInfo;
import com.winning.ihs.agentrt.find.engine.SearchDocument;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

/** McpToolInfo → SearchDocument */
public final class McpSearchDocumentAdapter {

    private McpSearchDocumentAdapter() {}

    public static SearchDocument toDocument(McpToolInfo tool) {
        Map<String, String> fields = new LinkedHashMap<>();
        String name = tool.originalName() != null ? tool.originalName() : "";
        String key = tool.key() != null ? tool.key() : "";
        fields.put("name", (name + " " + key).trim());
        fields.put("description", tool.description() != null ? tool.description() : "");
        fields.put("schema", McpLegacySearch.extractSchemaKeywords(tool.inputSchema()));
        String text = fields.values().stream()
                .filter(s -> !s.isBlank())
                .collect(Collectors.joining(" "));
        return SearchDocument.of(key.isBlank() ? name : key, text, fields);
    }
}
