package com.winning.ihs.agentrt.asset.avatar;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 分身 L1 访问记录与 LRU 驱逐 — 对应 TS AvatarCacheManager.ts。
 */
public class AvatarCacheManager {

    private static final Map<String, Long> accessLog = new ConcurrentHashMap<>();

    public static void recordAccess(String userId) {
        accessLog.put(userId, System.currentTimeMillis());
    }

    public static void evictLRU(int maxCached) {
        if (accessLog.size() <= maxCached) return;
        List<Map.Entry<String, Long>> users = new ArrayList<>(accessLog.entrySet());
        users.sort(Comparator.comparingLong(Map.Entry::getValue));
        int toEvict = users.size() - maxCached;
        for (int i = 0; i < toEvict; i++) {
            String userId = users.get(i).getKey();
            accessLog.remove(userId);
            AvatarService.evictUser(userId);
        }
    }

    public static int cachedCount() {
        return accessLog.size();
    }
}