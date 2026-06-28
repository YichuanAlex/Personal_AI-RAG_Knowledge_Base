package com.winning.ihs.agentrt.asset.avatar;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 分身注册表 — 解析完成后的 {@link AvatarInfo} 统一从此读取。
 *
 * <p>按 {@code userId → instanceId → AvatarInfo} 索引；一个用户可有多个分身。
 * 磁盘加载由 {@link AvatarService} 触发，加载结果写入本注册表。
 */
public final class AvatarRegistry {

    /** userId → (instanceId → AvatarInfo) */
    private static final Map<String, Map<String, AvatarInfo>> BY_USER = new ConcurrentHashMap<>();

    private AvatarRegistry() {}

    /** 按用户 + 实例 ID 获取分身；未加载时委托 {@link AvatarService} 拉取并注册。 */
    public static AvatarInfo get(String userId, String instanceId) {
        if (userId == null || userId.isBlank() || instanceId == null || instanceId.isBlank()) {
            return null;
        }
        if (AvatarService.isEnabled()) {
            AvatarCacheManager.recordAccess(userId);
        }
        AvatarInfo hit = getIfPresent(userId, instanceId);
        if (hit != null) {
            return hit;
        }
        if (!AvatarService.isEnabled()) {
            return null;
        }
        AvatarService.ensureUserLoaded(userId);
        return getIfPresent(userId, instanceId);
    }

    /** 仅查注册表，不触发加载。 */
    public static AvatarInfo getIfPresent(String userId, String instanceId) {
        if (userId == null || instanceId == null) {
            return null;
        }
        Map<String, AvatarInfo> userMap = BY_USER.get(userId);
        if (userMap == null) {
            return null;
        }
        AvatarInfo info = userMap.get(instanceId);
        if (info != null) {
            return info;
        }
        for (AvatarInfo avatar : userMap.values()) {
            if (instanceId.equals(avatar.getName())) {
                return avatar;
            }
        }
        return null;
    }

    /**
     * 按 instance_id 全局查找已加载的分身（不依赖 userId、不触发加载）。
     *
     * <p>instance_id 是分身的全局唯一标识，跨用户也能唯一定位。
     * 用于 a2ui-template 等接口在缺少 X-Agentrt-User-Id header 时的兜底解析。
     */
    public static AvatarInfo getByInstanceIdIfLoaded(String instanceId) {
        if (instanceId == null || instanceId.isBlank()) {
            return null;
        }
        for (Map<String, AvatarInfo> userMap : BY_USER.values()) {
            if (userMap == null) continue;
            AvatarInfo info = userMap.get(instanceId);
            if (info != null) {
                return info;
            }
            for (AvatarInfo avatar : userMap.values()) {
                if (instanceId.equals(avatar.getName())) {
                    return avatar;
                }
            }
        }
        return null;
    }

    /** 列出某用户已注册的全部分身；未加载时触发加载。 */
    public static List<AvatarInfo> list(String userId) {
        if (userId == null || userId.isBlank()) {
            return List.of();
        }
        if (AvatarService.isEnabled()) {
            AvatarCacheManager.recordAccess(userId);
        }
        if (!hasUser(userId) && AvatarService.isEnabled()) {
            AvatarService.ensureUserLoaded(userId);
        }
        Map<String, AvatarInfo> userMap = BY_USER.get(userId);
        if (userMap == null || userMap.isEmpty()) {
            return List.of();
        }
        return List.copyOf(userMap.values());
    }

    /** 该用户是否已有注册条目（不代表磁盘上无新分身，仅表示内存中已加载过）。 */
    public static boolean hasUser(String userId) {
        if (userId == null || userId.isBlank()) {
            return false;
        }
        Map<String, AvatarInfo> userMap = BY_USER.get(userId);
        return userMap != null && !userMap.isEmpty();
    }

    /** 注册或覆盖某用户的全部分身（由 {@link AvatarService} 加载后调用）。 */
    public static void registerAll(String userId, List<AvatarInfo> avatars) {
        if (userId == null || userId.isBlank()) {
            return;
        }
        Map<String, AvatarInfo> userMap = new ConcurrentHashMap<>();
        if (avatars != null) {
            for (AvatarInfo avatar : avatars) {
                if (avatar == null) continue;
                String instanceId = avatar.getInstanceId() != null ? avatar.getInstanceId() : avatar.getName();
                if (instanceId != null && !instanceId.isBlank()) {
                    userMap.put(instanceId, avatar);
                }
            }
        }
        BY_USER.put(userId, userMap);
    }

    /** 注册单个分身。 */
    public static void register(String userId, AvatarInfo avatar) {
        if (userId == null || userId.isBlank() || avatar == null) {
            return;
        }
        String instanceId = avatar.getInstanceId() != null ? avatar.getInstanceId() : avatar.getName();
        if (instanceId == null || instanceId.isBlank()) {
            return;
        }
        BY_USER.computeIfAbsent(userId, k -> new ConcurrentHashMap<>()).put(instanceId, avatar);
    }

    /** 清除某用户在注册表中的全部分身。 */
    public static void invalidateUser(String userId) {
        if (userId != null) {
            BY_USER.remove(userId);
        }
    }

    /** 清空全部注册表。 */
    public static void clear() {
        BY_USER.clear();
    }

    /** 快照当前已缓存的用户 ID（用于全面热加载前保留预热目标）。 */
    public static Set<String> snapshotCachedUserIds() {
        return new LinkedHashSet<>(BY_USER.keySet());
    }
}
