package com.winning.ihs.agentrt.core.digitalspace;

import com.winning.ihs.agentrt.base.mapper.MapperHolder;
import com.winning.ihs.agentrt.base.mapper.UserMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;

/**
 * 数字空间 doppel 仓：请求 {@code userId} → 本地目录用的 {@code user_code}（agentcc_users.user_code）。
 */
public final class DigitalSpaceUserResolver {

    private static final Logger log = LoggerFactory.getLogger(DigitalSpaceUserResolver.class);
    /** 仅用于从磁盘旧目录名解析，不再用于新路径拼接。 */
    private static final String LEGACY_DIR_PREFIX = "user-";

    private DigitalSpaceUserResolver() {}

    /**
     * 将 API 请求中的 userId 解析为 user_code（Git URL 片段，不含目录前缀）。
     */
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

    /** 本地 doppel 子目录名：裸 {@code userCode}（v2 无 {@code user-} 前缀）。 */
    public static String localDirKey(String userId) {
        return resolveUserCode(userId);
    }

    /** 从 doppel 顶层目录名解析 user_code（兼容 {@code user-admin} 等旧目录）。 */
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

    /** 定时 pull / 扫描：优先 .avatar-health 的 userId，否则目录名。 */
    public static String resolveUserIdFromRepoDir(Path repoDir) {
        if (repoDir == null) {
            return null;
        }
        String fromHealth = DigitalSpaceUserRepoHealth.readUserId(repoDir);
        if (fromHealth != null && !fromHealth.isBlank()) {
            return fromHealth;
        }
        return userCodeFromRepoDirName(repoDir.getFileName().toString());
    }

    private static UserMapper mapper() {
        MapperHolder holder = MapperHolder.INSTANCE;
        return holder != null ? holder.userMapper : null;
    }
}
