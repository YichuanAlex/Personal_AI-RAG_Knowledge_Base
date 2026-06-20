package com.winning.ihs.agentrt.asset.dgspace;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.AvatarAuthConfig;
import com.winning.ihs.agentrt.core.config.DgSpaceConfig;
import com.winning.ihs.agentrt.core.config.DgSpaceDoppelRepoConfig;
import com.winning.ihs.agentrt.core.config.DgSpaceRepoConfig;
import com.winning.ihs.agentrt.core.config.PlatformRepoConfig;
import com.winning.ihs.agentrt.core.git.GitCommandRunner;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 数字空间 Git 同步 — 平台单仓 + doppel 每用户一仓。 */
final class DgSpaceGitSync {

    private static final Logger log = LoggerFactory.getLogger(DgSpaceGitSync.class);
    private static final Map<String, Object> REPO_LOCKS = new ConcurrentHashMap<>();

    private DgSpaceGitSync() {}

    static boolean isGitSyncEnabled(AgentRTProp props) {
        return props.getDgSpace().getSync().isGitEnabled();
    }

    static Path localPath(AgentRTProp props, GitRepoKind kind, String userId) {
        return switch (kind) {
            case PLATFORM -> DgSpacePaths.repoRoot(props);
            case DOPPEL_USER -> DgSpacePaths.doppelUserRepo(props, userId);
        };
    }

    static Path ensure(AgentRTProp props, GitRepoKind kind, String userId) throws Exception {
        Path local = localPath(props, kind, userId);
        if (!isGitSyncEnabled(props)) {
            ensureParent(local);
            log.debug("Git sync disabled, using local path only: {} -> {}", kind, local);
            return local;
        }
        if (!isRepoKindConfigured(props, kind)) {
            ensureParent(local);
            return local;
        }
        String lockKey = kind.name() + ":" + (userId != null ? userId : "_");
        Object lock = REPO_LOCKS.computeIfAbsent(lockKey, k -> new Object());
        synchronized (lock) {
            try {
                if (isGitRepo(local)) {
                    return local;
                }
                if (GitCommandRunner.pathExists(local)) {
                    log.warn("Path exists but is not a git repo, skipping clone: {} -> {}", kind, local);
                    return local;
                }
                cloneRepo(props, kind, userId, local);
                return local;
            } finally {
                REPO_LOCKS.remove(lockKey);
            }
        }
    }

    static boolean pull(AgentRTProp props, GitRepoKind kind, String userId) throws Exception {
        if (!isGitSyncEnabled(props) || !isRepoKindConfigured(props, kind)) {
            return false;
        }
        Path local = ensure(props, kind, userId);
        if (!isGitRepo(local)) {
            return false;
        }
        AvatarAuthConfig auth = resolveAuth(props);
        if (auth != null && auth.getUsername() != null) {
            String authUrl = remoteUrl(props, kind, userId);
            if (authUrl != null && !authUrl.isBlank()) {
                GitCommandRunner.runGit(List.of("remote", "set-url", "origin", authUrl), local);
            }
        }
        String before = GitCommandRunner.gitHead(local);
        GitCommandRunner.runGit(List.of("pull", "--ff-only"), local);
        String after = GitCommandRunner.gitHead(local);
        boolean changed = before != null && after != null && !before.equals(after);
        if (changed) {
            log.info("Digital space repo {} updated: {} -> {}", kind, before, after);
        }
        return changed;
    }

    static boolean pullContent(AgentRTProp props, ContentKind kind, String userId) throws Exception {
        if (kind == ContentKind.DOPPEL) {
            return pull(props, GitRepoKind.DOPPEL_USER, userId);
        }
        return pull(props, GitRepoKind.PLATFORM, null);
    }

    static String remoteUrl(AgentRTProp props, GitRepoKind kind, String userId) {
        String raw = switch (kind) {
            case PLATFORM -> resolvePlatformUrl(props);
            case DOPPEL_USER -> props.getDgSpace().getDoppel().resolveUrl(userId);
        };
        if (raw == null || raw.isBlank()) {
            return raw;
        }
        return GitCommandRunner.buildAuthenticatedUrl(raw, resolveAuth(props));
    }

    static boolean isGitRepo(Path localPath) {
        return Files.isDirectory(localPath.resolve(".git"));
    }

    private static void ensureParent(Path local) throws Exception {
        if (local.getParent() != null) {
            Files.createDirectories(local.getParent());
        }
    }

    private static boolean isRepoKindConfigured(AgentRTProp props, GitRepoKind kind) {
        return switch (kind) {
            case PLATFORM -> props.getDgSpace().isPlatformGitConfigured();
            case DOPPEL_USER -> props.getDgSpace().getDoppel().isConfigured()
                    && props.getDgSpace().getDoppel().getBaseUrl() != null
                    && !props.getDgSpace().getDoppel().getBaseUrl().isBlank();
        };
    }

    private static String resolvePlatformUrl(AgentRTProp props) {
        DgSpaceConfig cfg = props.getDgSpace();
        PlatformRepoConfig platform = cfg.getPlatform();
        if (platform != null && platform.getUrl() != null && !platform.getUrl().isBlank()) {
            return platform.getUrl();
        }
        for (DgSpaceRepoConfig repo : List.of(cfg.getAgents(), cfg.getSystem(), cfg.getGroups())) {
            if (repo.isEnabled() && repo.getUrl() != null && !repo.getUrl().isBlank()) {
                return repo.getUrl();
            }
        }
        return null;
    }

    private static String resolvePlatformBranch(AgentRTProp props) {
        DgSpaceConfig cfg = props.getDgSpace();
        PlatformRepoConfig platform = cfg.getPlatform();
        if (platform != null && platform.getBranch() != null && !platform.getBranch().isBlank()) {
            return platform.getBranch();
        }
        for (DgSpaceRepoConfig repo : List.of(cfg.getAgents(), cfg.getSystem(), cfg.getGroups())) {
            if (repo.getBranch() != null && !repo.getBranch().isBlank()) {
                return repo.getBranch();
            }
        }
        return "main";
    }

    private static String resolveDoppelBranch(AgentRTProp props) {
        DgSpaceDoppelRepoConfig doppel = props.getDgSpace().getDoppel();
        if (doppel.getBranch() != null && !doppel.getBranch().isBlank()) {
            return doppel.getBranch();
        }
        return "main";
    }

    private static void cloneRepo(AgentRTProp props, GitRepoKind kind, String userId, Path local)
            throws Exception {
        String branch = switch (kind) {
            case PLATFORM -> resolvePlatformBranch(props);
            case DOPPEL_USER -> resolveDoppelBranch(props);
        };
        Files.createDirectories(local.getParent());
        String authUrl = remoteUrl(props, kind, userId);
        if (authUrl == null || authUrl.isBlank()) {
            throw new IllegalStateException("Git URL not configured for " + kind);
        }
        log.info("Cloning digital space repo {} for {}", kind, userId != null ? userId : "platform");
        GitCommandRunner.runGit(List.of(
                "clone", "--depth", "1", "--branch", branch, authUrl, local.toString()), null);
        if (kind == GitRepoKind.DOPPEL_USER && userId != null) {
            UserCodeResolver.writeRepoHealth(local, userId);
        }
    }

    private static AvatarAuthConfig resolveAuth(AgentRTProp props) {
        AvatarAuthConfig auth = props.getDgSpace().getAuth();
        if (auth != null && auth.getUsername() != null) {
            return auth;
        }
        return props.getAvatar().getAuth();
    }
}
