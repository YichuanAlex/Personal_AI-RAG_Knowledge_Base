package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.find.engine.SearchDocument;
import com.winning.ihs.agentrt.rest.model.RestToolInfo;
import com.winning.ihs.agentrt.rest.model.RestOperation;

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

    /** RestOperation → RestToolInfo（catalog 导出 / bench 用） */
    public static RestToolInfo fromOperation(RestOperation op) {
        if (op == null) {
            throw new IllegalArgumentException("operation required");
        }
        String toolKey = RestToolInfo.buildToolKey(
                op.partitionCode(), op.swaggerGroup(), op.operationId());
        return new RestToolInfo(
                toolKey,
                op.partitionCode(),
                op.swaggerGroup(),
                op.operationId(),
                op.path(),
                op.method(),
                mergeDescription(op.summary(), op.description()),
                op.tags() != null ? op.tags() : List.of());
    }

    public static SearchDocument toGoldenDocument(RestToolInfo info) {
        return RestSearchDocumentAdapter.toDocument(info);
    }

    private static String mergeDescription(String summary, String description) {
        String s = summary != null ? summary.trim() : "";
        String d = description != null ? description.trim() : "";
        if (s.isEmpty()) {
            return d;
        }
        if (d.isEmpty() || s.equals(d)) {
            return s;
        }
        return s + " " + d;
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
