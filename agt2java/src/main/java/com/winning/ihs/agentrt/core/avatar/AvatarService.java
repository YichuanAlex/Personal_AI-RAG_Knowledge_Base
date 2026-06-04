package com.winning.ihs.agentrt.core.avatar;

import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.resource.ResourceService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 数字分身 L1 缓存与加载 — 对应 TS AvatarService.ts。
 */
public class AvatarService {

    private static final Logger log = LoggerFactory.getLogger(AvatarService.class);

    private record CacheEntry(AgentInfo agent, long loadedAt) {}

    private static final Map<String, CacheEntry> cache = new ConcurrentHashMap<>();
    private static volatile AvatarBundleManager bundleManager;
    private static volatile boolean bundleManagerResolved;

    public static boolean isEnabled() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        return props.getDigitalSpace().getDoppel().isConfigured() || props.getAvatar().isConfigured();
    }

    private static AvatarBundleManager getBundleManager() {
        if (!bundleManagerResolved) {
            synchronized (AvatarService.class) {
                if (!bundleManagerResolved) {
                    bundleManager = AvatarBundleManager.fromConfig();
                    bundleManagerResolved = true;
                }
            }
        }
        return bundleManager;
    }

    public static AgentInfo getAvatar(String userId, String instanceId) {
        if (!isEnabled() || userId == null || userId.isBlank() || instanceId == null) {
            return null;
        }
        String cacheKey = userId + ":" + instanceId;
        CacheEntry cached = cache.get(cacheKey);
        if (cached != null) {
            AvatarCacheManager.recordAccess(userId);
            return cached.agent;
        }
        List<AgentInfo> avatars = loadAndCacheAvatars(userId);
        AvatarCacheManager.recordAccess(userId);
        return avatars.stream().filter(a -> instanceId.equals(a.getName())).findFirst().orElse(null);
    }

    public static List<AgentInfo> listAvatars(String userId) {
        if (!isEnabled() || userId == null || userId.isBlank()) {
            return List.of();
        }
        AvatarCacheManager.recordAccess(userId);
        boolean hasAll = cache.keySet().stream().anyMatch(k -> k.startsWith(userId + ":"));
        if (hasAll) {
            List<AgentInfo> result = new ArrayList<>();
            for (Map.Entry<String, CacheEntry> entry : cache.entrySet()) {
                if (entry.getKey().startsWith(userId + ":")) {
                    result.add(entry.getValue().agent);
                }
            }
            return result;
        }
        return loadAndCacheAvatars(userId);
    }

    public static void syncUser(String userId) throws Exception {
        AvatarBundleManager manager = getBundleManager();
        if (manager == null) return;
        Path localPath = manager.getLocalPath(userId);
        if (GitCommandRunner.pathExists(localPath)) {
            manager.pullRepo(localPath);
        } else {
            manager.ensureUserBundle(userId);
        }
        invalidateUser(userId);
    }

    public static void invalidateUser(String userId) {
        cache.keySet().removeIf(k -> k.startsWith(userId + ":"));
    }

    public static void evictUser(String userId) {
        AvatarBundleManager manager = getBundleManager();
        if (manager == null) return;
        try {
            manager.removeRepo(userId);
        } catch (Exception e) {
            log.warn("Avatar evict failed for {}: {}", userId, e.getMessage());
        }
        invalidateUser(userId);
    }

    private static List<AgentInfo> loadAndCacheAvatars(String userId) {
        AvatarBundleManager manager = getBundleManager();
        if (manager == null) return List.of();
        try {
            Path repoPath = manager.ensureUserBundle(userId);
            if (ResourceService.INSTANCE != null && ResourceService.isDigitalSpaceEnabled()) {
                ResourceService.INSTANCE.scanDoppelUserRepo(userId);
            }
            List<AgentInfo> avatars = AvatarConfigLoader.loadAvatars(repoPath, userId);
            for (AgentInfo agent : avatars) {
                cache.put(userId + ":" + agent.getName(), new CacheEntry(agent, System.currentTimeMillis()));
            }
            return avatars;
        } catch (Exception e) {
            log.warn("Failed to load avatars for user {}: {}", userId, e.getMessage());
            return List.of();
        }
    }
}