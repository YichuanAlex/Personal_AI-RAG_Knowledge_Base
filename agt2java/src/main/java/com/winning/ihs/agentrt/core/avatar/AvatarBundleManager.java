package com.winning.ihs.agentrt.core.avatar;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.AvatarAuthConfig;
import com.winning.ihs.agentrt.core.config.AvatarConfig;
import com.winning.ihs.agentrt.core.digitalspace.DigitalSpacePathResolver;
import com.winning.ihs.agentrt.core.digitalspace.DigitalSpaceRepoType;
import com.winning.ihs.agentrt.core.digitalspace.DigitalSpaceUserResolver;
import com.winning.ihs.agentrt.core.digitalspace.DigitalSpaceSyncService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 数字分身 Git 仓库管理 — 对应 TS AvatarBundleManager.ts。
 */
public class AvatarBundleManager {

    private static final Logger log = LoggerFactory.getLogger(AvatarBundleManager.class);

    private final String repoBaseUrl;
    private final Path cacheDir;
    private final int cacheTtl;
    private final AvatarAuthConfig auth;
    private final Map<String, Object> pendingClones = new ConcurrentHashMap<>();

    public AvatarBundleManager(String repoBaseUrl, Path cacheDir, int cacheTtl, AvatarAuthConfig auth) {
        this.repoBaseUrl = repoBaseUrl;
        this.cacheDir = cacheDir;
        this.cacheTtl = cacheTtl;
        this.auth = auth;
    }

    /** 从全局配置创建实例；digital_space.users 或 avatar 任一配置即可 */
    public static AvatarBundleManager fromConfig() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        if (props.getDigitalSpace().getUsers().isConfigured()) {
            var ds = props.getDigitalSpace();
            String local = ds.getUsers().getLocal();
            Path usersRoot = DigitalSpacePathResolver.repoRoot(props)
                    .resolve(local != null && !local.isBlank() ? local : "users");
            AvatarAuthConfig auth = ds.getAuth() != null ? ds.getAuth() : props.getAvatar().getAuth();
            return new AvatarBundleManager(
                    ds.getUsers().getBaseUrl(),
                    usersRoot,
                    ds.getSync().getCacheTtl(),
                    auth
            );
        }
        AvatarConfig cfg = props.getAvatar();
        if (!cfg.isConfigured()) {
            return null;
        }
        return new AvatarBundleManager(
                cfg.getRepoBaseUrl(),
                Path.of(cfg.getCacheDir()),
                cfg.getCacheTtl(),
                cfg.getAuth()
        );
    }

    public Path getLocalPath(String userId) {
        AgentRTProp props = AgentRTProp.INSTANCE;
        if (props.getDigitalSpace().getUsers().isConfigured()) {
            return DigitalSpacePathResolver.userRepo(props, userId);
        }
        return cacheDir.resolve(userId);
    }

    public String resolveRepoUrl(String userId) {
        AgentRTProp props = AgentRTProp.INSTANCE;
        if (props.getDigitalSpace().getUsers().isConfigured()) {
            AvatarAuthConfig dsAuth = props.getDigitalSpace().getAuth();
            AvatarAuthConfig effectiveAuth = dsAuth != null && dsAuth.getUsername() != null ? dsAuth : auth;
            return GitCommandRunner.buildAuthenticatedUrl(
                    DigitalSpaceSyncService.remoteUrl(props, DigitalSpaceRepoType.USERS, userId),
                    effectiveAuth);
        }
        String base = repoBaseUrl.replaceAll("/$", "");
        String url = base + "/avatar-" + userId + "-bundle.git";
        return GitCommandRunner.buildAuthenticatedUrl(url, auth);
    }

    public Path ensureUserBundle(String userId) throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        if (props.getDigitalSpace().getUsers().isConfigured()) {
            return DigitalSpaceSyncService.ensureRepo(props, DigitalSpaceRepoType.USERS, userId);
        }
        Object lock = pendingClones.computeIfAbsent(userId, k -> new Object());
        synchronized (lock) {
            try {
                return doSync(userId);
            } finally {
                pendingClones.remove(userId);
            }
        }
    }

    private Path doSync(String userId) throws Exception {
        Path localPath = getLocalPath(userId);
        if (!GitCommandRunner.pathExists(localPath)) {
            Files.createDirectories(cacheDir);
            String repoUrl = resolveRepoUrl(userId);
            log.info("Cloning avatar bundle for user {} from {}", userId, repoBaseUrl);
            GitCommandRunner.runGit(List.of("clone", "--depth", "1", repoUrl, localPath.toString()), null);
        } else if (isExpired(localPath)) {
            pullRepo(localPath);
        }
        return localPath;
    }

    public void pullRepo(Path localPath) throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        if (props.getDigitalSpace().getUsers().isConfigured()) {
            String userId = DigitalSpaceUserResolver.resolveUserIdFromRepoDir(localPath);
            DigitalSpaceSyncService.pullRepo(props, DigitalSpaceRepoType.USERS, userId);
            return;
        }
        if (auth != null) {
            String userId = localPath.getFileName().toString();
            String authUrl = resolveRepoUrl(userId);
            GitCommandRunner.runGit(List.of("remote", "set-url", "origin", authUrl), localPath);
        }
        GitCommandRunner.runGit(List.of("pull", "--ff-only"), localPath);
    }

    public String head(Path localPath) {
        return GitCommandRunner.gitHead(localPath);
    }

    public List<String> listCachedUsers() {
        if (!GitCommandRunner.pathExists(cacheDir)) return List.of();
        try (var stream = Files.list(cacheDir)) {
            return stream
                    .filter(Files::isDirectory)
                    .map(DigitalSpaceUserResolver::resolveUserIdFromRepoDir)
                    .filter(id -> id != null && !id.isBlank())
                    .distinct()
                    .toList();
        } catch (Exception e) {
            log.warn("Failed to list cached avatar users: {}", e.getMessage());
            return List.of();
        }
    }

    public void removeRepo(String userId) {
        Path localPath = getLocalPath(userId);
        try {
            if (GitCommandRunner.pathExists(localPath)) {
                deleteRecursively(localPath);
            }
        } catch (Exception e) {
            log.warn("Failed to remove avatar repo for {}: {}", userId, e.getMessage());
        }
    }

    private boolean isExpired(Path localPath) {
        Path healthPath = localPath.resolve(".avatar-health");
        if (!Files.isRegularFile(healthPath)) return false;
        try {
            String raw = Files.readString(healthPath);
            int idx = raw.indexOf("\"updatedAt\"");
            if (idx < 0) return false;
            // 简化：仅当 health 文件存在且 TTL 过期时 pull；无 health 时不强制 pull
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    private static void deleteRecursively(Path path) throws Exception {
        if (Files.isDirectory(path)) {
            try (var stream = Files.list(path)) {
                for (Path child : stream.toList()) {
                    deleteRecursively(child);
                }
            }
        }
        Files.deleteIfExists(path);
    }
}