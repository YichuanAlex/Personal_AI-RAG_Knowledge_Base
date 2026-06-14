package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.find.engine.SearchDocument;
import com.winning.ihs.agentrt.rest.model.RestToolInfo;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

/** RestToolInfo → SearchDocument 适配器，供 find SearchEngine 使用。 */
public final class RestSearchDocumentAdapter {

    private RestSearchDocumentAdapter() {}

    public static SearchDocument toDocument(RestToolInfo info) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("operationId", nullToEmpty(info.operationId()));
        fields.put("description", nullToEmpty(info.description()));
        fields.put("path", nullToEmpty(info.path()));
        fields.put("method", nullToEmpty(info.method()));
        fields.put("partitionCode", nullToEmpty(info.partitionCode()));
        fields.put("swaggerGroup", nullToEmpty(info.swaggerGroup()));
        if (info.tags() != null && !info.tags().isEmpty()) {
            fields.put("tag", info.tags().stream()
                    .filter(t -> t != null && !t.isBlank())
                    .collect(Collectors.joining(" ")));
        }
        String text = fields.values().stream()
                .filter(s -> !s.isBlank())
                .collect(Collectors.joining(" "));
        return SearchDocument.of(info.toolKey(), text, fields);
    }

    private static String nullToEmpty(String s) {
        return s != null ? s : "";
    }
}
