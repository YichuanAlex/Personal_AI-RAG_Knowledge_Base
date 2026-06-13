package com.winning.ihs.agentrt.core.shedule;

import com.winning.ihs.agentrt.base.service.AgentService;
import com.winning.ihs.agentrt.core.avatar.AvatarBundleManager;
import com.winning.ihs.agentrt.core.avatar.AvatarCacheManager;
import com.winning.ihs.agentrt.core.avatar.AvatarService;
import com.winning.ihs.agentrt.core.avatar.GitCommandRunner;
import com.winning.ihs.agentrt.core.bundle.BundleRuntime;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.dgspace.DgSpacePathResolver;
import com.winning.ihs.agentrt.core.dgspace.DgSpaceRepoType;
import com.winning.ihs.agentrt.core.dgspace.DgSpaceSyncService;
import com.winning.ihs.agentrt.core.dgspace.DgSpaceUserResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.IntervalTask;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** 定时拉取 dgspace 三仓并失效 Bundle 缓存。 */
@Component
public class BundlePullScheduler implements SchedulingConfigurer {

    private static final Logger log = LoggerFactory.getLogger(BundlePullScheduler.class);

    @Override
    public void configureTasks(ScheduledTaskRegistrar registrar) {
        AgentRTProp props = AgentRTProp.INSTANCE;
        if (!needsScheduler(props)) {
            log.info("Bundle pull scheduler skipped (no dgspace git sync or doppel cache work)");
            return;
        }
        long intervalMs = Math.max(30_000L, props.getDgSpace().getSync().getPullInterval() * 1000L);
        registrar.addFixedDelayTask(new IntervalTask(this::tick, intervalMs, 10_000L));
        log.info("Bundle pull scheduler started (intervalMs={})", intervalMs);
    }

    private static boolean needsScheduler(AgentRTProp props) {
        if (!props.getDgSpace().isConfigured()) {
            return AvatarService.isEnabled();
        }
        if (DgSpaceSyncService.isGitSyncEnabled(props)) {
            return true;
        }
        return props.getDgSpace().getDoppel().isConfigured();
    }

    public void tick() {
        try {
            AgentRTProp props = AgentRTProp.INSTANCE;
            if (props.getDgSpace().isConfigured()) {
                pullDgSpaceRepos(props);
            } else {
                pullCachedAvatarBundles();
            }
            AvatarCacheManager.evictLRU(resolveMaxCachedUsers(props));
        } catch (Exception e) {
            log.error("Bundle pull scheduler tick failed: {}", e.getMessage());
        }
    }

    static void pullDgSpaceRepos(AgentRTProp props) {
        if (!DgSpaceSyncService.isGitSyncEnabled(props)) {
            return;
        }
        try {
            if (props.getDgSpace().getAgents().isConfigured()
                    && DgSpaceSyncService.pullRepo(props, DgSpaceRepoType.AGENTS, null)) {
                reloadBundles();
            }
            if (props.getDgSpace().getSystem().isConfigured()
                    && DgSpaceSyncService.pullRepo(props, DgSpaceRepoType.SYSTEM, null)) {
                reloadBundles();
            }
            if (props.getDgSpace().getDoppel().isConfigured()) {
                for (String userId : listCachedDgSpaceUsers(props)) {
                    try {
                        Path localPath = DgSpacePathResolver.doppelUserRepo(props, userId);
                        String before = GitCommandRunner.gitHead(localPath);
                        DgSpaceSyncService.pullRepo(props, DgSpaceRepoType.DOPPEL, userId);
                        String after = GitCommandRunner.gitHead(localPath);
                        if (before != null && after != null && !before.equals(after)) {
                            AvatarService.invalidateUser(userId);
                            if (BundleRuntime.INSTANCE != null) {
                                BundleRuntime.INSTANCE.invalidateUser(userId);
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

    public static void reloadBundles() {
        if (BundleRuntime.INSTANCE != null && BundleRuntime.isDgSpaceEnabled()) {
            BundleRuntime.INSTANCE.invalidateCache();
        }
        if (AgentService.INSTANCE != null) {
            AgentService.INSTANCE.getAgentRegistry().clear();
            AgentService.INSTANCE.listAgents();
        }
    }

    private static int resolveMaxCachedUsers(AgentRTProp props) {
        if (props.getDgSpace().isConfigured()) {
            return props.getDgSpace().getSync().getMaxCachedUsers();
        }
        return props.getAvatar().getMaxCachedUsers();
    }

    private static List<String> listCachedDgSpaceUsers(AgentRTProp props) {
        AvatarBundleManager manager = AvatarBundleManager.fromConfig();
        if (manager != null) {
            List<String> cached = manager.listCachedUsers();
            if (!cached.isEmpty()) {
                return cached;
            }
        }
        Path doppelRoot = DgSpacePathResolver.doppelRoot(props);
        if (!Files.isDirectory(doppelRoot)) {
            return List.of();
        }
        try (var stream = Files.list(doppelRoot)) {
            return stream
                    .filter(Files::isDirectory)
                    .filter(DgSpaceSyncService::isGitRepo)
                    .map(DgSpaceUserResolver::resolveUserIdFromRepoDir)
                    .filter(id -> id != null && !id.isBlank())
                    .distinct()
                    .toList();
        } catch (Exception e) {
            log.warn("Failed to list cached digital space users: {}", e.getMessage());
            return List.of();
        }
    }

    private void pullCachedAvatarBundles() {
        if (!AvatarService.isEnabled()) {
            return;
        }
        try {
            AvatarBundleManager manager = AvatarBundleManager.fromConfig();
            if (manager == null) {
                return;
            }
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
}