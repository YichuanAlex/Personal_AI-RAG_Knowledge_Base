package com.winning.ihs.agentic.sync;

import com.winning.ihs.agentic.config.GitDspaceSyncProperties;
import com.winning.ihs.agentrt.asset.space.GitCommandRunner;
import com.winning.ihs.agentrt.core.config.AvatarAuthConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/** 同步 agents / system / 用户 doppel 仓到 git_dspace/。 */
@Service
public class GitDspaceSyncService {

    private static final Logger log = LoggerFactory.getLogger(GitDspaceSyncService.class);

    private final GitDspaceSyncProperties props;
    private final AtomicBoolean platformSyncing = new AtomicBoolean(false);
    private final Map<String, Object> userLocks = new ConcurrentHashMap<>();

    public GitDspaceSyncService(GitDspaceSyncProperties props) {
        this.props = props;
    }

    public Path workspaceRoot() {
        Path configured = Path.of(props.getDir());
        if (configured.isAbsolute()) {
            return configured.normalize();
        }
        Path runningDir = Path.of(System.getProperty("user.dir")).toAbsolutePath().normalize();
        Path parent = runningDir.getParent();
        if (parent == null) {
            parent = runningDir;
        }
        return parent.resolve(configured).normalize();
    }

    /** 仅同步 agents / system（启动与定时任务）。 */
    public void syncPlatformRepos() {
        if (!props.isEnabled()) {
            log.debug("Git dspace sync disabled");
            return;
        }
        if (!platformSyncing.compareAndSet(false, true)) {
            log.debug("Git dspace platform sync already running, skip");
            return;
        }
        try {
            Path root = workspaceRoot();
            Files.createDirectories(root);
            log.info("Git dspace platform sync started: {}", root);

            AvatarAuthConfig auth = buildAuth();
            syncRepo("agents", props.agentsUrl(), root.resolve(props.getAgents().getLocal()), auth);
            syncRepo("system", props.systemUrl(), root.resolve(props.getSystem().getLocal()), auth);

            log.info("Git dspace platform sync finished: {}", root);
        } catch (Exception e) {
            log.warn("Git dspace platform sync failed: {}", e.getMessage());
        } finally {
            platformSyncing.set(false);
        }
    }

    /** 同步指定 userCode 的 doppel 仓（前端注册后触发）。 */
    public void syncUserRepo(String userCode) {
        if (!props.isEnabled()) {
            return;
        }
        if (userCode == null || userCode.isBlank()) {
            return;
        }
        String code = userCode.trim();
        Object lock = userLocks.computeIfAbsent(code, k -> new Object());
        synchronized (lock) {
            try {
                Path root = workspaceRoot();
                Files.createDirectories(root);
                log.info("Git dspace user sync started: userCode={}", code);

                AvatarAuthConfig auth = buildAuth();
                Path userLocal = root.resolve(props.getUser().getLocal()).resolve(code);
                syncRepo("user-" + code, props.userUrl(code), userLocal, auth);

                log.info("Git dspace user sync finished: userCode={}", code);
            } catch (Exception e) {
                log.warn("Git dspace user sync failed ({}): {}", code, e.getMessage());
            } finally {
                userLocks.remove(code);
            }
        }
    }

    private AvatarAuthConfig buildAuth() {
        AvatarAuthConfig auth = new AvatarAuthConfig();
        auth.setUsername(props.getUsername());
        auth.setPassword(props.getPassword());
        return auth;
    }

    private void syncRepo(String name, String remoteUrl, Path local, AvatarAuthConfig auth) {
        try {
            String authUrl = GitCommandRunner.buildAuthenticatedUrl(remoteUrl, auth);
            if (isGitRepo(local)) {
                GitCommandRunner.runGit(List.of("remote", "set-url", "origin", authUrl), local);
                String before = GitCommandRunner.gitHead(local);
                GitCommandRunner.runGit(List.of("pull", "--ff-only"), local);
                String after = GitCommandRunner.gitHead(local);
                if (before != null && after != null && !before.equals(after)) {
                    log.info("Git dspace repo {} updated: {} -> {}", name, before, after);
                } else {
                    log.debug("Git dspace repo {} up to date", name);
                }
                return;
            }
            if (GitCommandRunner.pathExists(local) && !isEmptyDir(local)) {
                log.warn("Git dspace repo {} path exists but is not a git repo: {}", name, local);
                return;
            }
            if (local.getParent() != null) {
                Files.createDirectories(local.getParent());
            }
            log.info("Cloning git dspace repo {} -> {}", name, local);
            GitCommandRunner.runGit(List.of(
                    "clone", "--depth", "1", "--branch", props.getBranch(), authUrl, local.toString()), null);
        } catch (Exception e) {
            log.warn("Git dspace repo {} sync failed ({}): {}", name, local, e.getMessage());
        }
    }

    private static boolean isGitRepo(Path local) {
        return Files.isDirectory(local.resolve(".git"));
    }

    private static boolean isEmptyDir(Path local) throws Exception {
        if (!Files.exists(local)) {
            return true;
        }
        try (var stream = Files.list(local)) {
            return stream.findAny().isEmpty();
        }
    }
}
