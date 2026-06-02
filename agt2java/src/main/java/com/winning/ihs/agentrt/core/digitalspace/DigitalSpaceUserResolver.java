package com.winning.ihs.agentrt.core.digitalspace;

import com.winning.ihs.agentrt.base.mapper.MapperHolder;
import com.winning.ihs.agentrt.base.mapper.UserMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;

/**
 * 数字空间用户仓：请求 {@code userId} → Git/本地路径用的 {@code user_code}（agentcc_users.user_code）。
 */
public final class DigitalSpaceUserResolver {

    private static final Logger log = LoggerFactory.getLogger(DigitalSpaceUserResolver.class);
    private static final String USER_REPO_PREFIX = "user-";

    private DigitalSpaceUserResolver() {}

    /**
     * 将 API 请求中的 userId 解析为 user_code（Git URL 片段，不含 {@code user-} 前缀）。
     * DB 无记录时 fallback 为原 userId（便于 dev 直接传 user_code）。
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

    /**
     * 本地 checkout 目录名：{@code user-{usercode}}，与 Git 仓 {@code user-{usercode}-repo} 对齐。
     */
    public static String localDirKey(String userId) {
        return userRepoDirName(resolveUserCode(userId));
    }

    /** {@code user_code} → 本地目录名 {@code user-{usercode}} */
    public static String userRepoDirName(String userCode) {
        if (userCode == null || userCode.isBlank()) {
            return userCode;
        }
        String code = userCode.trim();
        if (code.startsWith(USER_REPO_PREFIX)) {
            return code;
        }
        return USER_REPO_PREFIX + code;
    }

    /** 从本地目录名解析 user_code（去掉 {@code user-} 前缀） */
    public static String userCodeFromRepoDirName(String dirName) {
        if (dirName == null || dirName.isBlank()) {
            return dirName;
        }
        String name = dirName.trim();
        if (name.startsWith(USER_REPO_PREFIX)) {
            return name.substring(USER_REPO_PREFIX.length());
        }
        return name;
    }

    /** 定时 pull / 扫描：优先 .avatar-health 的 userId，否则 legacy 目录名 */
    public static String resolveUserIdFromRepoDir(Path repoDir) {
        if (repoDir == null) {
            return null;
        }
        String fromHealth = DigitalSpaceUserRepoHealth.readUserId(repoDir);
        if (fromHealth != null && !fromHealth.isBlank()) {
            return fromHealth;
        }
        return repoDir.getFileName().toString();
    }

    private static UserMapper mapper() {
        MapperHolder holder = MapperHolder.INSTANCE;
        return holder != null ? holder.userMapper : null;
    }
}
