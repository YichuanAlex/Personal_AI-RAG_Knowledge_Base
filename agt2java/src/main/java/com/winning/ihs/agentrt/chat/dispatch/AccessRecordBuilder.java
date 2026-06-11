package com.winning.ihs.agentrt.chat.dispatch;

import com.winning.ihs.agentrt.chat.state.ProcessorContext;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;;
import com.winning.ihs.agentrt.base.model.MessagePart;


/**
 * Access record builder — mirrors TS session/prompt/one/AccessRecordBuilder.ts 1:1.
 *
 * TS AccessRecordBuilder builds permission access records (allow/deny/ask)
 * from tool call metadata, tracking which files/resources a tool accessed.
 *
 * Java adaptation: tracks tool access patterns (file paths, commands, resources)
 * for permission auditing and replay.
 */
public class AccessRecordBuilder {


    /** 线程安全的会话访问记录存储 */
    private static final Map<String, List<AccessRecord>> sessionRecords = new ConcurrentHashMap<>();

    /**
     * Build access record from tool call — mirrors TS AccessRecordBuilder.
     * Extracts file paths, commands, and resources from tool result metadata.
     */
    public static void buildAccessRecord(MessagePart toolPart, ProcessorContext ctx) {
        if (toolPart == null || ctx == null) return;

        AccessRecord record = new AccessRecord();
        record.setTimestamp(System.currentTimeMillis());

        // Extract tool name from part metadata
        if (toolPart.getType() != null) {
            record.setToolName(toolPart.getType().name());
        }

        // Extract file paths from tool result text
        if (toolPart.getText() != null) {
            String content = toolPart.getText();
            // Scan for file paths (common patterns: /path/to/file, ./relative/path)
            if (content.contains("/")) {
                String[] lines = content.split("\n");
                for (String line : lines) {
                    String trimmed = line.strip();
                    if (trimmed.startsWith("/") || trimmed.startsWith("./") || trimmed.startsWith("../")) {
                        record.getAccessedPaths().add(trimmed.split("\\s+")[0]);
                    }
                }
            }
        }

        // Determine access level based on tool type
        String toolName = record.getToolName();
        if (toolName != null) {
            if (toolName.contains("read") || toolName.contains("get") || toolName.contains("search")) {
                record.setAccessLevel("read");
            } else if (toolName.contains("write") || toolName.contains("edit") || toolName.contains("apply")) {
                record.setAccessLevel("write");
            } else if (toolName.contains("bash") || toolName.contains("exec") || toolName.contains("run")) {
                record.setAccessLevel("execute");
            }
        }

        // Store in session context
        String sessionId = ctx.getSessionID();
        sessionRecords.computeIfAbsent(sessionId, k -> new ArrayList<>()).add(record);
    }

    /**
     * Get all access records for a session.
     */
    public static List<AccessRecord> getRecords(String sessionId) {
        return new ArrayList<>(sessionRecords.getOrDefault(sessionId, List.of()));
    }

    /**
     * Clear access records for a session.
     */
    public static void clearRecords(String sessionId) {
        sessionRecords.remove(sessionId);
    }
}