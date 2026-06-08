package com.winning.ihs.agentrt.chat.resolve;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.MsgPartType;

/**
    * Resolve file part
    * resolves file references into FilePart objects:
    * Java adaptation: uses java.nio.file to check file existence and read content
 */
public class ResolveFilePart {

    /**
        * Resolve a file reference into a Part
        * @param filePath  The file path to resolve
        * @param sessionId The session ID
        * @param messageId The message ID
        * @return A Part representing the file, or null if not found
     */
    public static MessagePart resolveFilePart(String filePath, String sessionId, String messageId) {
        Path path = Path.of(filePath);

        // Check if path exists
        if (!Files.exists(path)) {
            // Path doesn't exist — return placeholder text part
            return MessagePart.builder()
                    .type(MsgPartType.TEXT)
                    .id("part_file_" + System.nanoTime())
                    .sessionID(sessionId)
                    .messageID(messageId)
                    .text("[File not found: " + filePath + "]")
                    .build();
        }

        // Directory
        if (Files.isDirectory(path)) {
            return MessagePart.builder()
                    .type(MsgPartType.TEXT)
                    .id("part_dir_" + System.nanoTime())
                    .sessionID(sessionId)
                    .messageID(messageId)
                    .text("[Directory: " + filePath + " — contains " + countEntries(path) + " entries]")
                    .build();
        }

        // File
        try {
            // For text files, include content preview
            String content = Files.readString(path);
            if (content.length() > 2000) {
                content = content.substring(0, 2000) + "\n... (truncated)";
            }
            return MessagePart.builder()
                    .type(MsgPartType.TEXT)
                    .id("part_file_" + System.nanoTime())
                    .sessionID(sessionId)
                    .messageID(messageId)
                    .text("[File: " + filePath + "]\n" + content)
                    .build();
        } catch (IOException e) {
            return MessagePart.builder()
                    .type(MsgPartType.TEXT)
                    .id("part_file_err_" + System.nanoTime())
                    .sessionID(sessionId)
                    .messageID(messageId)
                    .text("[File read error: " + filePath + " — " + e.getMessage() + "]")
                    .build();
        }
    }

    /** Count entries in directory — helper for directory Part */
    private static int countEntries(Path dir) {
        try {
            return (int) Files.list(dir).count();
        } catch (IOException e) {
            return 0;
        }
    }
}