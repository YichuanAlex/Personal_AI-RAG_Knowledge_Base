package com.winning.ihs.agentrt.chat.handler;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.chat.state.ProcessorContext;
import com.winning.ihs.agentrt.msg.part.ToolState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.messages.AssistantMessage;

import java.util.Map;
import java.util.LinkedHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 处理流式工具输入生命周期（pending/running）。
 */
final class ToolChunkHandler {
    private static final Logger log = LoggerFactory.getLogger(ToolChunkHandler.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private ToolChunkHandler() {}

    static void handleChunk(AssistantMessage msg, ProcessorContext ctx,
                            StringBuilder textAccumulator, AtomicBoolean textStartedRef,
                            AtomicReference<MessagePart> currentTextPartRef,
                            String sessionID, String messageID) {
        if (msg.getToolCalls() == null || msg.getToolCalls().isEmpty()) {
            return;
        }
        String upcomingToolName = msg.getToolCalls().get(0).name();
        // 同一轮流式里先 text 后 tool 时：先封存 text，避免前端只依赖增量导致漏渲染
        TextChunkHandler.flushBeforeTools(ctx, currentTextPartRef, textAccumulator, upcomingToolName);
        textStartedRef.set(false);
        for (AssistantMessage.ToolCall tc : msg.getToolCalls()) {
            String callId = tc.id();
            String frontendToolName = tc.name();
            String args = tc.arguments();
            boolean firstSeen = !ctx.getToolcalls().containsKey(callId);
            if (firstSeen) {
                ctx.recordFirstChunkIfNeeded("tool");
            }
            MessagePart existing = ctx.getOrCreateToolCall(callId, frontendToolName);
            String currentRaw = existing.getState() != null && existing.getState().getRaw() != null
                    ? existing.getState().getRaw() : "";
            String delta = args != null ? args : "";
            String newRaw = mergeToolArgsRaw(currentRaw, delta);
            Map<String, Object> pendingInput = extractPendingInput(
                    frontendToolName,
                    existing.getState() != null ? existing.getState().getInput() : Map.of(),
                    newRaw,
                    sessionID
            );
            boolean shouldEmitPending = firstSeen || !delta.isEmpty();
            StreamPhase pendingPhase = firstSeen ? StreamPhase.START : StreamPhase.DELTA;
            ToolPhaseHandler.handle(
                    ToolPhaseEvent.of(
                            pendingPhase,
                            callId,
                            frontendToolName,
                            newRaw,
                            pendingInput,
                            sessionID,
                            messageID,
                            shouldEmitPending
                    ),
                    ctx
            );

            if (DeltaWriteFlusher.isContentFlushTool(frontendToolName) && shouldEmitPending) {
                DeltaWriteFlusher.maybeFlush(
                        callId, frontendToolName, pendingInput, newRaw, ctx);
            }

            // input_end: 参数完整后再转 running
            if (looksLikeCompleteArgs(newRaw)) {
                Map<String, Object> parsed = parseArgsToMap(newRaw);
                if ("write_content".equals(frontendToolName)) {
                    parsed = DeltaWriteFlusher.enrichContentInput(sessionID, parsed);
                }
                // write_begin 的增量落盘只在参数完整（path 已读全）时触发，
                // 避免流式过程中对半截 path（如 "周" → "周朝历史"）逐个创建空文件。
                if ("write_begin".equals(frontendToolName)) {
                    DeltaWriteFlusher.maybeFlushBegin(callId, parsed, newRaw, ctx);
                }
                ToolPhaseHandler.handle(
                        ToolPhaseEvent.of(
                                StreamPhase.END,
                                callId,
                                frontendToolName,
                                newRaw,
                                parsed,
                                sessionID,
                                messageID,
                                true
                        ),
                        ctx
                );
            }
        }
    }

    private static String mergeToolArgsRaw(String currentRaw, String chunkArgs) {
        String prev = currentRaw != null ? currentRaw : "";
        if (chunkArgs == null || chunkArgs.isEmpty()) {
            return prev;
        }
        if (prev.isEmpty()) {
            return chunkArgs;
        }
        // Spring AI 合并后可能下发累计 arguments；OpenAI SSE 原生为 delta 片段
        if (chunkArgs.startsWith(prev)) {
            return chunkArgs;
        }
        if (prev.startsWith(chunkArgs)) {
            return prev;
        }
        return prev + chunkArgs;
    }

    private static boolean looksLikeCompleteArgs(String args) {
        String trimmed = args.trim();
        return trimmed.startsWith("{") && trimmed.endsWith("}");
    }

    private static Map<String, Object> parseArgsToMap(String argsJson) {
        if (argsJson == null || argsJson.isEmpty()) {
            return Map.of();
        }
        try {
            return MAPPER.readValue(argsJson, new TypeReference<Map<String, Object>>() {});
        } catch (Exception e) {
            log.warn("Failed to parse tool args JSON: {}", e.getMessage());
            return Map.of("_rawArgs", argsJson);
        }
    }

    private static Map<String, Object> extractPendingInput(String toolName,
                                                           Map<String, Object> currentInput,
                                                           String raw,
                                                           String sessionId) {
        Map<String, Object> merged = new LinkedHashMap<>(currentInput != null ? currentInput : Map.of());
        if (raw == null || raw.isEmpty()) {
            return merged;
        }
        if ("write_begin".equals(toolName)) {
            String path = pickString(
                    extractPartialJsonStringField(raw, "filePath"),
                    extractPartialJsonStringField(raw, "path")
            );
            putIfPresent(merged, "filePath", path);
            putIfPresent(merged, "path", path);
            return merged;
        }
        if ("write_content".equals(toolName)) {
            putIfPresent(merged, "content", extractPartialJsonStringField(raw, "content"));
            String path = WriteSessionState.pathFor(sessionId);
            putIfPresent(merged, "filePath", path);
            putIfPresent(merged, "path", path);
            return merged;
        }
        if ("write".equals(toolName)) {
            putIfPresent(merged, "filePath", pickString(
                    extractPartialJsonStringField(raw, "filePath"),
                    extractPartialJsonStringField(raw, "path")
            ));
            putIfPresent(merged, "path", pickString(
                    extractPartialJsonStringField(raw, "path"),
                    extractPartialJsonStringField(raw, "filePath")
            ));
            putIfPresent(merged, "content", extractPartialJsonStringField(raw, "content"));
            return merged;
        }
        if ("edit".equals(toolName)) {
            putIfPresent(merged, "filePath", pickString(
                    extractPartialJsonStringField(raw, "filePath"),
                    extractPartialJsonStringField(raw, "path")
            ));
            putIfPresent(merged, "newString", extractPartialJsonStringField(raw, "newString"));
            return merged;
        }
        return merged;
    }

    private static void putIfPresent(Map<String, Object> map, String key, String value) {
        if (value != null && !value.isBlank()) {
            map.put(key, value);
        }
    }

    private static String pickString(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v;
            }
        }
        return "";
    }

    private static String extractPartialJsonStringField(String raw, String field) {
        if (raw == null || raw.isEmpty() || field == null || field.isEmpty()) {
            return "";
        }
        String key = "\"" + field + "\"";
        int idx = raw.indexOf(key);
        if (idx < 0) {
            return "";
        }
        int i = idx + key.length();
        while (i < raw.length()) {
            char c = raw.charAt(i);
            if (c == ' ' || c == ':' || c == '\n' || c == '\r' || c == '\t') {
                i++;
                continue;
            }
            break;
        }
        if (i >= raw.length() || raw.charAt(i) != '"') {
            return "";
        }
        i++;
        StringBuilder sb = new StringBuilder();
        while (i < raw.length()) {
            char c = raw.charAt(i);
            if (c == '\\' && i + 1 < raw.length()) {
                char next = raw.charAt(i + 1);
                switch (next) {
                    case 'n' -> sb.append('\n');
                    case 't' -> sb.append('\t');
                    case 'r' -> sb.append('\r');
                    case '"', '\\', '/' -> sb.append(next);
                    case 'u' -> {
                        if (i + 5 < raw.length()) {
                            String hex = raw.substring(i + 2, i + 6);
                            if (hex.matches("[0-9a-fA-F]{4}")) {
                                sb.append((char) Integer.parseInt(hex, 16));
                                i += 6;
                                continue;
                            }
                        }
                        sb.append(next);
                    }
                    default -> sb.append(next);
                }
                i += 2;
                continue;
            }
            if (c == '"') {
                break;
            }
            sb.append(c);
            i++;
        }
        return sb.toString();
    }

    /** 流结束时将仍为 pending 的工具提升到 running，避免执行阶段 startTime 为空。 */
    static void finalizeOpenToolCalls(ProcessorContext ctx, String sessionID, String messageID) {
        for (MessagePart part : ctx.getToolcalls().values()) {
            if (part.getState() == null) {
                continue;
            }
            ToolState.ToolStatus status = part.getState().getStatus();
            if (status != ToolState.ToolStatus.PENDING) {
                continue;
            }
            String raw = part.getState().getRaw();
            if (raw == null || raw.isBlank()) {
                continue;
            }
            Map<String, Object> parsed = parseArgsToMap(raw);
            if ("write_content".equals(part.getTool())) {
                parsed = DeltaWriteFlusher.enrichContentInput(sessionID, parsed);
            }
            ToolPhaseHandler.handle(
                    ToolPhaseEvent.of(
                            StreamPhase.END,
                            part.getCallID(),
                            part.getTool(),
                            raw,
                            parsed,
                            sessionID,
                            messageID,
                            true
                    ),
                    ctx
            );
        }
    }

}
