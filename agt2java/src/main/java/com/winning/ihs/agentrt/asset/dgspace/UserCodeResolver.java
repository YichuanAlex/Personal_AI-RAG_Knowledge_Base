package com.winning.ihs.agentrt.asset.dgspace;

import com.winning.ihs.agentrt.base.mapper.MapperHolder;
import com.winning.ihs.agentrt.base.mapper.UserMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 数字空间 doppel 仓：请求 {@code userId} → 本地目录用的 {@code user_code}。
 */
public final class UserCodeResolver {

    private static final Logger log = LoggerFactory.getLogger(UserCodeResolver.class);
    private static final String LEGACY_DIR_PREFIX = "user-";
    private static final String HEALTH_FILE = ".avatar-health";
    private static final Pattern USER_ID = Pattern.compile("\"userId\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern USER_CODE = Pattern.compile("\"userCode\"\\s*:\\s*\"([^\"]+)\"");

    private UserCodeResolver() {}

    public static String resolveUserCode(String userId) {
        if (userId == null || userId.isBlank()) {
            return userId;
        }
        UserMapper mapper = mapper();
        if (mapper != null) {
            try {
                String userCode = mapper.getUserCodeById(userId.trim());
                if (userCode != null && !userCode.isBlank()) {
                    return userCode.trim();
                }
            } catch (Exception e) {
                log.debug("Resolve user_code failed for {}: {}", userId, e.getMessage());
            }
        }
        log.debug("user_code not found for userId {}, fallback to raw id for Git/path", userId);
        return userId.trim();
    }

    public static String localDirKey(String userId) {
        return resolveUserCode(userId);
    }

    public static String userCodeFromRepoDirName(String dirName) {
        if (dirName == null || dirName.isBlank()) {
            return dirName;
        }
        String name = dirName.trim();
        if (name.startsWith(LEGACY_DIR_PREFIX)) {
            return name.substring(LEGACY_DIR_PREFIX.length());
        }
        return name;
    }

    public static String resolveUserIdFromRepoDir(Path repoDir) {
        if (repoDir == null) {
            return null;
        }
        String fromHealth = readHealthUserId(repoDir);
        if (fromHealth != null && !fromHealth.isBlank()) {
            return fromHealth;
        }
        return userCodeFromRepoDirName(repoDir.getFileName().toString());
    }

    static void writeRepoHealth(Path repoRoot, String userId) {
        if (repoRoot == null || userId == null || userId.isBlank()) {
            return;
        }
        try {
            String userCode = resolveUserCode(userId);
            String json = "{\"userId\":\"" + escape(userId) + "\",\"userCode\":\""
                    + escape(userCode) + "\",\"updatedAt\":" + System.currentTimeMillis() + "}";
            Files.writeString(repoRoot.resolve(HEALTH_FILE), json);
        } catch (IOException e) {
            log.debug("Failed to write {} under {}: {}", HEALTH_FILE, repoRoot, e.getMessage());
        }
    }

    private static String readHealthUserId(Path repoRoot) {
        String raw = readHealthRaw(repoRoot);
        if (raw == null) {
            return null;
        }
        Matcher m = USER_ID.matcher(raw);
        return m.find() ? m.group(1) : null;
    }

    private static String readHealthRaw(Path repoRoot) {
        if (repoRoot == null) {
            return null;
        }
        Path file = repoRoot.resolve(HEALTH_FILE);
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try {
            return Files.readString(file);
        } catch (IOException e) {
            return null;
        }
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static UserMapper mapper() {
        MapperHolder holder = MapperHolder.INSTANCE;
        return holder != null ? holder.userMapper : null;
    }
}
