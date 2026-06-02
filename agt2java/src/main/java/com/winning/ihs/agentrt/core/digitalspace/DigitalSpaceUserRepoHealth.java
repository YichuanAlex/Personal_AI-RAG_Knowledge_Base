package com.winning.ihs.agentrt.core.digitalspace;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 用户仓 {@code .avatar-health} — 记录 userId/userCode，供定时 pull 与目录名解耦。 */
public final class DigitalSpaceUserRepoHealth {

    private static final Logger log = LoggerFactory.getLogger(DigitalSpaceUserRepoHealth.class);
    private static final String FILE_NAME = ".avatar-health";
    private static final Pattern USER_ID = Pattern.compile("\"userId\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern USER_CODE = Pattern.compile("\"userCode\"\\s*:\\s*\"([^\"]+)\"");

    private DigitalSpaceUserRepoHealth() {}

    public static void write(Path repoRoot, String userId) {
        if (repoRoot == null || userId == null || userId.isBlank()) {
            return;
        }
        try {
            String userCode = DigitalSpaceUserResolver.resolveUserCode(userId);
            String json = "{\"userId\":\"" + escape(userId) + "\",\"userCode\":\""
                    + escape(userCode) + "\",\"updatedAt\":" + System.currentTimeMillis() + "}";
            Files.writeString(repoRoot.resolve(FILE_NAME), json);
        } catch (IOException e) {
            log.debug("Failed to write {} under {}: {}", FILE_NAME, repoRoot, e.getMessage());
        }
    }

    public static String readUserId(Path repoRoot) {
        String raw = readRaw(repoRoot);
        if (raw == null) return null;
        Matcher m = USER_ID.matcher(raw);
        return m.find() ? m.group(1) : null;
    }

    public static String readUserCode(Path repoRoot) {
        String raw = readRaw(repoRoot);
        if (raw == null) return null;
        Matcher m = USER_CODE.matcher(raw);
        return m.find() ? m.group(1) : null;
    }

    private static String readRaw(Path repoRoot) {
        if (repoRoot == null) return null;
        Path file = repoRoot.resolve(FILE_NAME);
        if (!Files.isRegularFile(file)) return null;
        try {
            return Files.readString(file);
        } catch (IOException e) {
            return null;
        }
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
