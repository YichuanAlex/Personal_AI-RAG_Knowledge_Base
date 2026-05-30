package com.winning.ihs.agentrt.core.bundle;

import com.winning.ihs.agentrt.base.service.AgentService;
import com.winning.ihs.agentrt.core.avatar.AvatarBundleManager;
import com.winning.ihs.agentrt.core.avatar.AvatarCacheManager;
import com.winning.ihs.agentrt.core.avatar.AvatarService;
import com.winning.ihs.agentrt.core.avatar.GitCommandRunner;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.BundleConfig;
import com.winning.ihs.agentrt.core.digitalspace.DigitalSpacePathResolver;
import com.winning.ihs.agentrt.core.digitalspace.DigitalSpaceRepoType;
import com.winning.ihs.agentrt.core.digitalspace.DigitalSpaceSyncService;
import com.winning.ihs.agentrt.core.resource.ResourceService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.IntervalTask;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/**
 * 定时拉取 avatar 与 git bundle — 对应 TS BundlePullScheduler.ts。
 */
@Component
public class BundlePullScheduler implements SchedulingConfigurer {

    private static final Logger log = LoggerFactory.getLogger(BundlePullScheduler.class);

    @Override
    public void configureTasks(ScheduledTaskRegistrar registrar) {
        AgentRTProp props = AgentRTProp.INSTANCE;
        long intervalMs = Math.max(30_000L, resolvePullIntervalSeconds(props) * 1000L);
        long initialDelayMs = 10_000L;
        registrar.addFixedDelayTask(new IntervalTask(this::tick, intervalMs, initialDelayMs));
        boolean digitalSpace = props.getDigitalSpace().isConfigured();
        long gitBundles = digitalSpace ? 0
                : props.getBundles().stream().filter(BundleConfig::hasGit).count();
        log.info("Bundle pull scheduler started (intervalMs={}, initialDelayMs={}, digitalSpace={}, gitBundles={})",
                intervalMs, initialDelayMs, digitalSpace, gitBundles);
    }

    private static int resolvePullIntervalSeconds(AgentRTProp props) {
        if (props.getDigitalSpace().isConfigured()) {
            return props.getDigitalSpace().getSync().getPullInterval();
        }
        return props.getAvatar().getPullInterval();
    }

    void tick() {
        try {
            AgentRTProp props = AgentRTProp.INSTANCE;
            if (props.getDigitalSpace().isConfigured()) {
                pullDigitalSpaceRepos(props);
            } else {
                pullCachedAvatarBundles();
                pullAgentBundles();
            }
            AvatarCacheManager.evictLRU(resolveMaxCachedUsers(props));
        } catch (Exception e) {
            log.error("Bundle pull scheduler tick failed: {}", e.getMessage());
        }
    }

    static void pullDigitalSpaceRepos(AgentRTProp props) {
        if (!DigitalSpaceSyncService.isGitSyncEnabled(props)) {
            return;
        }
        try {
            if (props.getDigitalSpace().getAgents().isConfigured()) {
                if (DigitalSpaceSyncService.pullRepo(props, DigitalSpaceRepoType.AGENTS, null)) {
                    reloadAllBundles();
                }
            }
            if (props.getDigitalSpace().getSystem().isConfigured()) {
                if (DigitalSpaceSyncService.pullRepo(props, DigitalSpaceRepoType.SYSTEM, null)) {
                    reloadDigitalSpaceResources();
                }
            }
            if (props.getDigitalSpace().getUsers().isConfigured()) {
                for (String userId : listCachedDigitalSpaceUsers(props)) {
                    try {
                        Path localPath = DigitalSpacePathResolver.userRepo(props, userId);
                        String before = GitCommandRunner.gitHead(localPath);
                        DigitalSpaceSyncService.pullRepo(props, DigitalSpaceRepoType.USERS, userId);
                        String after = GitCommandRunner.gitHead(localPath);
                        if (before != null && after != null && !before.equals(after)) {
                            AvatarService.invalidateUser(userId);
                            if (ResourceService.INSTANCE != null) {
                                ResourceService.INSTANCE.invalidateUser(userId);
                                ResourceService.INSTANCE.scanUserRepo(userId);
                            }
                            log.info("Digital space user repo updated, cache invalidated for user {}", userId);
                        }
                    } catch (Exception e) {
                        log.warn("Pull digital space user repo failed for {}: {}", userId, e.getMessage());
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Digital space pull failed: {}", e.getMessage());
        }
    }

    private static int resolveMaxCachedUsers(AgentRTProp props) {
        if (props.getDigitalSpace().isConfigured()) {
            return props.getDigitalSpace().getSync().getMaxCachedUsers();
        }
        return props.getAvatar().getMaxCachedUsers();
    }

    private static List<String> listCachedDigitalSpaceUsers(AgentRTProp props) {
        AvatarBundleManager manager = AvatarBundleManager.fromConfig();
        if (manager != null) {
            List<String> cached = manager.listCachedUsers();
            if (!cached.isEmpty()) {
                return cached;
            }
        }
        Path usersRoot = DigitalSpacePathResolver.userRepo(props, "_").getParent();
        if (!Files.isDirectory(usersRoot)) {
            return List.of();
        }
        try (var stream = Files.list(usersRoot)) {
            return stream
                    .filter(Files::isDirectory)
                    .filter(p -> DigitalSpaceSyncService.isGitRepo(p))
                    .map(p -> p.getFileName().toString())
                    .toList();
        } catch (Exception e) {
            log.warn("Failed to list cached digital space users: {}", e.getMessage());
            return List.of();
        }
    }

    private void pullCachedAvatarBundles() {
        if (!AvatarService.isEnabled()) return;
        try {
            AvatarBundleManager manager = AvatarBundleManager.fromConfig();
            if (manager == null) return;
            for (String userId : manager.listCachedUsers()) {
                try {
                    Path localPath = manager.getLocalPath(userId);
                    String before = manager.head(localPath);
                    manager.pullRepo(localPath);
                    String after = manager.head(localPath);
                    if (before != null && after != null && !before.equals(after)) {
                        AvatarService.invalidateUser(userId);
                        log.info("Avatar bundle updated, cache invalidated for user {}", userId);
                    }
                } catch (Exception e) {
                    log.warn("Pull avatar bundle failed for {}: {}", userId, e.getMessage());
                }
            }
        } catch (Exception e) {
            log.debug("Avatar pull skipped: {}", e.getMessage());
        }
    }

    private void pullAgentBundles() {
        List<BundleConfig> bundles = AgentRTProp.INSTANCE.getBundles();
        boolean hasGit = bundles.stream().anyMatch(BundleConfig::hasGit);
        if (!hasGit) {
            log.debug("Bundle pull tick: no git bundles configured");
            return;
        }
        log.debug("Bundle pull tick: syncing {} git bundle(s)", bundles.stream().filter(BundleConfig::hasGit).count());
        Set<String> changed = GitBundleSyncer.syncAllBundles(bundles, GitBundleSyncer.configBaseDir());
        if (!changed.isEmpty()) {
            log.info("Agent bundles updated, reloading: {}", changed);
            reloadAllBundles();
        }
    }

    public static void reloadAllBundles() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        BundleLoader loader = BundleLoader.INSTANCE;
        if (loader != null) {
            for (BundleConfig config : props.getBundles()) {
                if (config.isEnabled()) {
                    loader.reloadBundle(config.getId());
                }
            }
        }
        reloadDigitalSpaceResources();
        if (AgentService.INSTANCE != null) {
            AgentService.INSTANCE.getAgentRegistry().clear();
            AgentService.INSTANCE.listAgents();
        }
    }

    private static void reloadDigitalSpaceResources() {
        if (ResourceService.INSTANCE != null && ResourceService.isDigitalSpaceEnabled()) {
            ResourceService.INSTANCE.invalidateCache();
        }
    }
}