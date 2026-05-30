package com.winning.ihs.agentrt.core.bundle;

import com.winning.ihs.agentrt.core.avatar.GitCommandRunner;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.BundleConfig;
import com.winning.ihs.agentrt.core.digitalspace.DigitalSpaceRepoType;
import com.winning.ihs.agentrt.core.digitalspace.DigitalSpaceSyncService;
import com.winning.ihs.agentrt.core.config.BundleGitConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Agent bundle Git 同步 — 对应 TS GitBundleSyncer.ts。
 */
public class GitBundleSyncer {

    private static final Logger log = LoggerFactory.getLogger(GitBundleSyncer.class);

    private GitBundleSyncer() {}

    public static void ensureBundles(List<BundleConfig> bundles, Path baseDir) {
        int gitCount = 0;
        for (BundleConfig bundle : bundles) {
            if (!bundle.isEnabled() || !bundle.hasGit()) continue;
            gitCount++;
            ensureOne(bundle, baseDir);
        }
        if (gitCount > 0) {
            log.info("Git bundle ensure finished for {} bundle(s), baseDir={}", gitCount, baseDir);
        }
    }

    private static void ensureOne(BundleConfig bundle, Path baseDir) {
        Path localPath = GitCommandRunner.resolvePath(bundle.getPath(), baseDir);
        if (isGitRepo(localPath)) return;
        if (GitCommandRunner.pathExists(localPath)) {
            log.warn("Bundle path exists but is not a git repo, skipping clone: {} -> {}",
                    bundle.getId(), localPath);
            return;
        }
        BundleGitConfig git = bundle.getGit();
        try {
            GitCommandRunner.runSingleFlight("clone:" + bundle.getId(), () -> {
                try {
                    Files.createDirectories(localPath.getParent());
                    String branch = git.getBranch() != null ? git.getBranch() : "main";
                    String authUrl = GitCommandRunner.buildAuthenticatedUrl(git.getUrl(), git.getAuth());
                    log.info("Cloning bundle {} from {}", bundle.getId(), git.getUrl());
                    GitCommandRunner.runGit(List.of(
                            "clone", "--depth", "1", "--branch", branch, authUrl, localPath.toString()), null);
                } catch (Exception e) {
                    log.error("Clone bundle {} failed: {}", bundle.getId(), e.getMessage());
                }
            });
        } catch (Exception e) {
            log.error("Clone bundle {} failed: {}", bundle.getId(), e.getMessage());
        }
    }

    public static Set<String> syncAllBundles(List<BundleConfig> bundles, Path baseDir) {
        AgentRTProp props = AgentRTProp.INSTANCE;
        if (props.getDigitalSpace().getAgents().isConfigured()) {
            Set<String> changed = new HashSet<>();
            try {
                if (DigitalSpaceSyncService.pullRepo(props, DigitalSpaceRepoType.AGENTS, null)) {
                    changed.add("agents");
                }
            } catch (Exception e) {
                log.warn("Sync agents repo failed: {}", e.getMessage());
            }
            return changed;
        }
        Set<String> changed = new HashSet<>();
        for (BundleConfig bundle : bundles) {
            if (!bundle.isEnabled() || !bundle.hasGit()) continue;
            try {
                if (syncBundle(bundle, baseDir)) {
                    changed.add(bundle.getId());
                }
            } catch (Exception e) {
                log.warn("Sync bundle {} failed: {}", bundle.getId(), e.getMessage());
            }
        }
        return changed;
    }

    public static boolean syncBundle(BundleConfig bundle, Path baseDir) throws Exception {
        Path localPath = GitCommandRunner.resolvePath(bundle.getPath(), baseDir);
        if (!GitCommandRunner.pathExists(localPath)) {
            log.warn("Bundle path not found, skipping sync: {} -> {}", bundle.getId(), localPath);
            return false;
        }
        BundleGitConfig git = bundle.getGit();
        if (git.getAuth() != null) {
            String authUrl = GitCommandRunner.buildAuthenticatedUrl(git.getUrl(), git.getAuth());
            GitCommandRunner.runGit(List.of("remote", "set-url", "origin", authUrl), localPath);
        }
        String before = GitCommandRunner.gitHead(localPath);
        GitCommandRunner.runGit(List.of("pull", "--ff-only"), localPath);
        String after = GitCommandRunner.gitHead(localPath);
        boolean changed = before != null && after != null && !before.equals(after);
        if (changed) {
            log.info("Bundle {} updated: {} -> {}", bundle.getId(), before, after);
        }
        return changed;
    }

    public static Path configBaseDir() {
        String configDir = System.getenv("AGENTRT_CONFIG_DIR");
        if (configDir != null && !configDir.isBlank()) {
            return Path.of(configDir).getParent() != null ? Path.of(configDir).getParent() : Path.of(configDir);
        }
        return Path.of(System.getProperty("user.dir"));
    }

    public static void ensureConfiguredBundles() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        if (props.getDigitalSpace().getAgents().isConfigured()) {
            try {
                DigitalSpaceSyncService.ensureRepo(props, DigitalSpaceRepoType.AGENTS, null);
            } catch (Exception e) {
                log.warn("Ensure agents repo failed: {}", e.getMessage());
            }
            return;
        }
        ensureBundles(props.getBundles(), configBaseDir());
    }

    private static boolean isGitRepo(Path localPath) {
        return Files.isDirectory(localPath.resolve(".git"));
    }
}