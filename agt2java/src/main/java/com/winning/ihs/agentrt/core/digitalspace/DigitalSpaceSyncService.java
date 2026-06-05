package com.winning.ihs.agentrt.core.digitalspace;

import com.winning.ihs.agentrt.core.avatar.GitCommandRunner;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.AvatarAuthConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 数字空间 Git 同步 — 统一 clone / pull / per-repo lock。
 */
public final class DigitalSpaceSyncService {

    private static final Logger log = LoggerFactory.getLogger(DigitalSpaceSyncService.class);

    private static final Map<String, Object> REPO_LOCKS = new ConcurrentHashMap<>();

    private DigitalSpaceSyncService() {}

    /** {@code digital_space.sync.git_enabled}，false 时不 clone/pull，只读本地 {@code repo_root} */
    public static boolean isGitSyncEnabled(AgentRTProp props) {
        return props.getDigitalSpace().getSync().isGitEnabled();
    }

    public static Path localPath(AgentRTProp props, DigitalSpaceRepoType type, String userId) {
        return switch (type) {
            case SYSTEM -> DigitalSpacePathResolver.systemRepo(props);
            case AGENTS -> DigitalSpacePathResolver.agentsRepo(props);
            case DOPPEL -> DigitalSpacePathResolver.doppelUserRepo(props, userId);
        };
    }

    public static String remoteUrl(AgentRTProp props, DigitalSpaceRepoType type, String userId) {
        String raw = switch (type) {
            case SYSTEM -> props.getDigitalSpace().getSystem().getUrl();
            case AGENTS -> props.getDigitalSpace().getAgents().getUrl();
            case DOPPEL -> props.getDigitalSpace().getDoppel().resolveUrl(userId);
        };
        return GitCommandRunner.buildAuthenticatedUrl(raw, resolveAuth(props));
    }

    public static Path ensureRepo(AgentRTProp props, DigitalSpaceRepoType type, String userId)
            throws Exception {
        Path local = localPath(props, type, userId);
        if (!isGitSyncEnabled(props)) {
            if (local.getParent() != null) {
                Files.createDirectories(local.getParent());
            }
            log.debug("Git sync disabled, using local path only: {} -> {}", type, local);
            return local;
        }
        String lockKey = type.name() + ":" + (userId != null ? userId : "_");
        Object lock = REPO_LOCKS.computeIfAbsent(lockKey, k -> new Object());
        synchronized (lock) {
            try {
                if (isGitRepo(local)) {
                    return local;
                }
                if (GitCommandRunner.pathExists(local)) {
                    log.warn("Path exists but is not a git repo, skipping clone: {} -> {}",
                            type, local);
                    return local;
                }
                cloneRepo(props, type, userId, local);
                return local;
            } finally {
                REPO_LOCKS.remove(lockKey);
            }
        }
    }

    public static boolean pullRepo(AgentRTProp props, DigitalSpaceRepoType type, String userId)
            throws Exception {
        if (!isGitSyncEnabled(props)) {
            return false;
        }
        Path local = ensureRepo(props, type, userId);
        if (!isGitRepo(local)) {
            return false;
        }
        AvatarAuthConfig auth = resolveAuth(props);
        if (auth != null && auth.getUsername() != null) {
            String authUrl = remoteUrl(props, type, userId);
            GitCommandRunner.runGit(List.of("remote", "set-url", "origin", authUrl), local);
        }
        String before = GitCommandRunner.gitHead(local);
        GitCommandRunner.runGit(List.of("pull", "--ff-only"), local);
        String after = GitCommandRunner.gitHead(local);
        boolean changed = before != null && after != null && !before.equals(after);
        if (changed) {
            log.info("Digital space repo {} updated: {} -> {}", type, before, after);
        }
        return changed;
    }

    public static boolean isGitRepo(Path localPath) {
        return Files.isDirectory(localPath.resolve(".git"));
    }

    private static void cloneRepo(AgentRTProp props, DigitalSpaceRepoType type, String userId, Path local)
            throws Exception {
        String branch = switch (type) {
            case SYSTEM -> props.getDigitalSpace().getSystem().getBranch();
            case AGENTS -> props.getDigitalSpace().getAgents().getBranch();
            case DOPPEL -> props.getDigitalSpace().getDoppel().getBranch();
        };
        if (branch == null || branch.isBlank()) {
            branch = "main";
        }
        Files.createDirectories(local.getParent());
        String authUrl = remoteUrl(props, type, userId);
        log.info("Cloning digital space repo {} for {}", type, userId != null ? userId : type.name().toLowerCase());
        GitCommandRunner.runGit(List.of(
                "clone", "--depth", "1", "--branch", branch, authUrl, local.toString()), null);
        if (type == DigitalSpaceRepoType.DOPPEL && userId != null) {
            DigitalSpaceUserRepoHealth.write(local, userId);
        }
    }

    private static AvatarAuthConfig resolveAuth(AgentRTProp props) {
        AvatarAuthConfig auth = props.getDigitalSpace().getAuth();
        if (auth != null && auth.getUsername() != null) {
            return auth;
        }
        return props.getAvatar().getAuth();
    }
}
