package com.winning.ihs.agentrt.core.digitalspace;

import com.winning.ihs.agentrt.base.mapper.MapperHolder;
import com.winning.ihs.agentrt.base.mapper.UserMapper;

/**
 * 数字空间用户仓：请求 {@code userId} → Git/本地路径用的 {@code user_code}（agentcc_users.user_code）。
 */
public final class DigitalSpaceUserResolver {

    private DigitalSpaceUserResolver() {}

    /**
     * 将 API 请求中的 userId 解析为 user_code（用户仓目录名 / URL 片段）。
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
            } catch (Exception ignored) {
                // 无 DB 或查询失败时使用 fallback
            }
        }
        return userId.trim();
    }

    /** 本地 checkout 目录名（user_code） */
    public static String localDirKey(String userId) {
        return resolveUserCode(userId);
    }

    private static UserMapper mapper() {
        MapperHolder holder = MapperHolder.INSTANCE;
        return holder != null ? holder.userMapper : null;
    }
}
