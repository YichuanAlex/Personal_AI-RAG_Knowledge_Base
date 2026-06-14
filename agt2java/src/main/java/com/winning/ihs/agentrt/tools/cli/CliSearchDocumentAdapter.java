package com.winning.ihs.agentrt.tools.cli;

import com.winning.ihs.agentrt.find.engine.SearchDocument;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

public final class CliSearchDocumentAdapter {

    private CliSearchDocumentAdapter() {}

    public static SearchDocument toDocument(CliToolEntry entry) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("name", joinNonBlank(entry.exposeAs(), entry.toolCode(), entry.displayName()));
        fields.put("description", nullToEmpty(entry.description()));
        fields.put("schema", nullToEmpty(entry.inputSchemaJson()));
        fields.put("package", nullToEmpty(entry.packageCode()));
        String text = fields.values().stream().filter(s -> !s.isBlank()).collect(Collectors.joining(" "));
        return SearchDocument.of(entry.exposeAs(), text.trim(), fields);
    }

    private static String nullToEmpty(String s) {
        return s != null ? s : "";
    }

    private static String joinNonBlank(String... parts) {
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (part != null && !part.isBlank()) {
                if (!sb.isEmpty()) {
                    sb.append(' ');
                }
                sb.append(part);
            }
        }
        return sb.toString();
    }
}
