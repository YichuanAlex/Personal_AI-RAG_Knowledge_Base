package com.winning.ihs.agentrt.chat.handler;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.Map;

/**
 * 将工具原始返回值转为前端可展示的纯文本 — 对齐 TS {@code ToolResultHandler} 的 output 字段。
 * <p>
 * Spring AI {@code bash} 等工具返回 {@code {"stdout":"...","stderr":"...","exitCode":0}}，
 * 若直接写入 {@code ToolState.output}，终端 UI 只能看到命令、看不到输出。
 */
public final class ToolOutputText {

    /** ObjectMapper 实例 — 用于解析 JSON 格式的工具返回值 */
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private ToolOutputText() {}

    public static String fromToolResult(String toolName, String rawResult) {
        if (rawResult == null || rawResult.isBlank()) {
            return "";
        }
        String trimmed = rawResult.trim();
        if (!trimmed.startsWith("{") && !trimmed.startsWith("[")) {
            return rawResult;
        }
        try {
            Map<String, Object> map = MAPPER.readValue(trimmed, new TypeReference<>() {});
            return fromMap(map);
        } catch (Exception e) {
            return rawResult;
        }
    }

    @SuppressWarnings("unchecked")
    static String fromMap(Map<String, Object> map) {
        if (map == null || map.isEmpty()) {
            return "";
        }
        Object nested = map.get("output");
        if (nested instanceof String s && !s.isBlank()) {
            return s;
        }
        if (nested instanceof Map<?, ?> nestedMap) {
            String fromNested = fromMap((Map<String, Object>) nestedMap);
            if (!fromNested.isBlank()) {
                return fromNested;
            }
        }
        if (map.containsKey("stdout") || map.containsKey("stderr")) {
            StringBuilder sb = new StringBuilder();
            appendField(sb, map.get("stdout"));
            appendField(sb, map.get("stderr"));
            if (sb.length() > 0) {
                return sb.toString().trim();
            }
        }
        Object content = map.get("content");
        if (content instanceof Iterable<?> blocks) {
            StringBuilder sb = new StringBuilder();
            for (Object block : blocks) {
                if (block instanceof Map<?, ?> blockMap) {
                    Object type = blockMap.get("type");
                    if ("text".equals(type) && blockMap.get("text") instanceof String text) {
                        appendField(sb, text);
                    }
                }
            }
            if (sb.length() > 0) {
                return sb.toString().trim();
            }
        }
        Object message = map.get("message");
        if (message instanceof String s && !s.isBlank()) {
            return s;
        }
        return trimmedMapFallback(map);
    }

    private static void appendField(StringBuilder sb, Object value) {
        if (value == null) {
            return;
        }
        String s = String.valueOf(value);
        if (s.isBlank()) {
            return;
        }
        if (sb.length() > 0) {
            sb.append("\n");
        }
        sb.append(s);
    }

    private static String trimmedMapFallback(Map<String, Object> map) {
        try {
            return MAPPER.writeValueAsString(map);
        } catch (Exception e) {
            return String.valueOf(map);
        }
    }
}
