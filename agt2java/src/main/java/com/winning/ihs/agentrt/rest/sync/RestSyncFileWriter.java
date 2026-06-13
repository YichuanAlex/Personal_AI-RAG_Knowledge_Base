package com.winning.ihs.agentrt.rest.sync;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** 同步落盘：内容未变则不写文件，避免无意义 git diff */
final class RestSyncFileWriter {

    private RestSyncFileWriter() {}

    static boolean writeIfChanged(Path file, String content) throws IOException {
        if (file.getParent() != null) {
            Files.createDirectories(file.getParent());
        }
        if (Files.isRegularFile(file)) {
            String existing = Files.readString(file);
            if (existing.equals(content)) {
                return false;
            }
        }
        Files.writeString(file, content);
        return true;
    }

    static boolean contentHashMatches(Path catalogFile, String expectedHash) {
        if (expectedHash == null || expectedHash.isBlank() || !Files.isRegularFile(catalogFile)) {
            return false;
        }
        try {
            for (String line : Files.readAllLines(catalogFile)) {
                String trimmed = line.strip();
                if (trimmed.startsWith("\"contentHash\"")) {
                    int colon = trimmed.indexOf(':');
                    if (colon < 0) {
                        return false;
                    }
                    String value = trimmed.substring(colon + 1).strip();
                    if (value.endsWith(",")) {
                        value = value.substring(0, value.length() - 1).strip();
                    }
                    return expectedHash.equals(value.replace("\"", ""));
                }
            }
        } catch (Exception ignored) {
            // fall through
        }
        return false;
    }

    static boolean needsLegacyRewrite(Path catalogFile) {
        if (!Files.isRegularFile(catalogFile)) {
            return false;
        }
        try {
            String text = Files.readString(catalogFile);
            return text.contains("\"host\"")
                    || text.contains("\"sourceUrl\" : \"http");
        } catch (Exception ignored) {
            return false;
        }
    }
}
