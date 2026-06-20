package com.winning.ihs.agentrt.asset.avatar;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.asset.space.DgspaceService;
import com.winning.ihs.agentrt.asset.space.GitCommandRunner;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 数字分身加载与 Git 同步 — 解析结果写入 {@link AvatarRegistry}。
 */
public class AvatarService {

    private static final Logger log = LoggerFactory.getLogger(AvatarService.class);

    /** 防止同一 userId 并发重复加载。 */
    private static final ConcurrentHashMap<String, Object> LOAD_LOCKS = new ConcurrentHashMap<>();

    private static volatile AvatarBundleManager bundleManager;
    private static volatile boolean bundleManagerResolved;

    private AvatarService() {}

    public static boolean isEnabled() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        return props.getDgSpace().getDoppel().isConfigured() || props.getAvatar().isConfigured();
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

    /** 若注册表尚无该用户条目，则从 doppel 仓加载并注册。 */
    public static void ensureUserLoaded(String userId) {
        if (!isEnabled() || userId == null || userId.isBlank()) {
            return;
        }
        if (AvatarRegistry.hasUser(userId)) {
            return;
        }
        Object lock = LOAD_LOCKS.computeIfAbsent(userId, k -> new Object());
        synchronized (lock) {
            if (AvatarRegistry.hasUser(userId)) {
                return;
            }
            AvatarRegistry.registerAll(userId, loadFromDisk(userId));
        }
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
        AvatarRegistry.invalidateUser(userId);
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

    private static List<AvatarInfo> loadFromDisk(String userId) {
        AvatarBundleManager manager = getBundleManager();
        if (manager == null) return List.of();
        try {
            Path repoPath = manager.ensureUserBundle(userId);
            if (DgspaceService.INSTANCE != null && DgspaceService.isEnabled()) {
                DgspaceService.INSTANCE.invalidateUser(userId);
            }
            return AvatarConfigLoader.loadAvatars(repoPath, userId);
        } catch (Exception e) {
            log.warn("Failed to load avatars for user {}: {}", userId, e.getMessage());
            return List.of();
        }
    }
}
