package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.find.model.SearchDocument;
import com.winning.ihs.agentrt.rest.model.RestToolInfo;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** Golden dataset / bench 用 SearchDocument ↔ RestToolInfo 转换 */
public final class RestGoldenBridge {

    private RestGoldenBridge() {}

    public static RestToolInfo toRestToolInfo(SearchDocument doc) {
        Map<String, String> f = doc.getFields();
        String id = doc.getId();
        String partition = f.getOrDefault("partitionCode", "default");
        String group = f.getOrDefault("swaggerGroup", "default");
        String opId = f.getOrDefault("operationId", id);
        List<String> tags = parseTags(f.get("tag"));
        return new RestToolInfo(
                id,
                partition,
                group,
                opId,
                f.getOrDefault("path", ""),
                f.getOrDefault("method", "GET"),
                f.getOrDefault("description", doc.getText()),
                tags);
    }

    public static List<RestToolInfo> toRestToolInfos(List<SearchDocument> docs) {
        return docs.stream().map(RestGoldenBridge::toRestToolInfo).toList();
    }

    private static List<String> parseTags(String tagField) {
        if (tagField == null || tagField.isBlank()) {
            return List.of();
        }
        return Arrays.stream(tagField.split("\\s+"))
                .filter(t -> !t.isBlank())
                .toList();
    }
}
