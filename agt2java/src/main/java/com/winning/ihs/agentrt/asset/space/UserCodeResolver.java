package com.winning.ihs.agentrt.asset.space;

import com.winning.ihs.agentrt.base.mapper.MapperHolder;
import com.winning.ihs.agentrt.base.mapper.UserMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.asset.space.DgSpacePaths;
import com.winning.ihs.agentrt.base.server.RequestCtx;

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
        String fromCtx = RequestCtx.currentUserCode();
        if (fromCtx != null && !fromCtx.isBlank()) {
            return fromCtx.trim();
        }
        String fromHealth = resolveUserCodeFromDoppelHealth(userId.trim());
        if (fromHealth != null && !fromHealth.isBlank()) {
            return fromHealth.trim();
        }
        log.debug("user_code not found for userId {}, fallback to raw id for Git/path", userId);
        return userId.trim();
    }

    /** 扫描 doppel/{userCode}/.avatar-health，按 userId 反查 userCode（DB 未配置时的兜底）。 */
    static String resolveUserCodeFromDoppelHealth(String userId) {
        if (userId == null || userId.isBlank()) {
            return null;
        }
        try {
            AgentRTProp prop = AgentRTProp.INSTANCE;
            if (prop == null || !prop.getDgSpace().isConfigured()) {
                return null;
            }
            Path doppelRoot = DgSpacePaths.doppelRoot(prop);
            if (!Files.isDirectory(doppelRoot)) {
                return null;
            }
            try (var stream = Files.list(doppelRoot)) {
                for (Path userDir : stream.filter(Files::isDirectory).toList()) {
                    String dirName = userDir.getFileName().toString();
                    if (DgSpacePaths.isHiddenOrSharedDir(dirName)) {
                        continue;
                    }
                    String healthUserId = resolveUserIdFromRepoDir(userDir);
                    if (userId.equals(healthUserId)) {
                        return userCodeFromRepoDirName(dirName);
                    }
                }
            }
        } catch (Exception e) {
            log.debug("Doppel health scan failed for userId {}: {}", userId, e.getMessage());
        }
        return null;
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

    public static void writeRepoHealth(Path repoRoot, String userId) {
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
