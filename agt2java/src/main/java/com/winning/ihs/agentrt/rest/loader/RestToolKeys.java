package com.winning.ihs.agentrt.rest.loader;

/** Rest tool_key 编解码 — 格式 {partition}__{group}__{operationId} */
public final class RestToolKeys {

    private static final String SEP = "__";

    private RestToolKeys() {}

    public static String build(String partitionCode, String swaggerGroup, String operationId) {
        return sanitize(partitionCode) + SEP + sanitize(swaggerGroup) + SEP + sanitize(operationId);
    }

    public static Parsed parse(String toolKey) {
        if (toolKey == null || toolKey.isBlank()) {
            return null;
        }
        String[] parts = toolKey.split(SEP, 3);
        if (parts.length < 3) {
            return null;
        }
        return new Parsed(parts[0], parts[1], parts[2]);
    }

    public static String sanitize(String s) {
        if (s == null) {
            return "";
        }
        return s.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    public record Parsed(String partitionCode, String swaggerGroup, String operationId) {}
}
