package com.winning.ihs.agentrt.core.memory;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.time.LocalDate;
import java.util.Map;
import java.util.regex.Pattern;

/** MemoryExtractJob 辅助：metadata 构建、流水日期规范化、来源会话解析 */
final class MemoryExtractSupport {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Pattern LEADING_DATE = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}[：:]\\s*");

    private MemoryExtractSupport() {}

    static String buildMetadata(String sourceSessionId, LocalDate date) {
        return String.format("{\"sourceSessionId\":\"%s\",\"date\":\"%s\"}", sourceSessionId, date);
    }

    /** 去掉 LLM 可能编造的日期前缀，统一为 metadata 中的当日日期 */
    static String normalizeJournalContent(String content, LocalDate date) {
        if (content == null || content.isBlank() || date == null) {
            return content;
        }
        String body = LEADING_DATE.matcher(content.trim()).replaceFirst("");
        if (body.isBlank()) {
            return content.trim();
        }
        return date + "：" + body;
    }

    static String sourceSessionIdFromMetadata(String metadataJson) {
        if (metadataJson == null || metadataJson.isBlank()) {
            return null;
        }
        try {
            Map<String, Object> meta = JSON.readValue(metadataJson, new TypeReference<>() {});
            Object sessionId = meta.get("sourceSessionId");
            if (sessionId instanceof String s && !s.isBlank()) {
                return s.trim();
            }
        } catch (Exception ignored) {
            // fallback below
        }
        int key = metadataJson.indexOf("\"sourceSessionId\"");
        if (key < 0) return null;
        int colon = metadataJson.indexOf(':', key);
        if (colon < 0) return null;
        int start = metadataJson.indexOf('"', colon + 1);
        if (start < 0) return null;
        int end = metadataJson.indexOf('"', start + 1);
        if (end <= start) return null;
        String value = metadataJson.substring(start + 1, end).trim();
        return value.isEmpty() ? null : value;
    }
}
