package com.winning.ihs.agentrt.core.shedule;

import com.winning.ihs.agentrt.asset.avatar.AvatarBundleManager;
import com.winning.ihs.agentrt.asset.avatar.AvatarCacheManager;
import com.winning.ihs.agentrt.asset.avatar.AvatarService;
import com.winning.ihs.agentrt.asset.space.DgspaceService;
import com.winning.ihs.agentrt.chat.resolve.BuiltinJobRegistry;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.IntervalTask;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.springframework.stereotype.Component;

/** 定时拉取 dgspace 仓库；仅 git pull 有变更时调用 {@link DgspaceService#reload()} 热加载。 */
@Component
public class BundlePullScheduler implements SchedulingConfigurer {

    private static final Logger log = LoggerFactory.getLogger(BundlePullScheduler.class);

    @Override
    public void configureTasks(ScheduledTaskRegistrar registrar) {
        AgentRTProp props = AgentRTProp.INSTANCE;
        boolean needs = needsScheduler(props);
        if (BuiltinJobRegistry.INSTANCE != null) {
            BuiltinJobRegistry.INSTANCE.registerInternal(
                    "internal.bundle-pull", "fixed_delay",
                    "fixed_delay:" + Math.max(30, props.getDgSpace().getSync().getPullInterval()) + "s",
                    needs);
        }
        if (!needs) {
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
        return true;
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
        DgspaceService svc = DgspaceService.INSTANCE != null
                ? DgspaceService.INSTANCE
                : DgspaceService.view(props);
        if (svc == null) {
            return;
        }
        if (!svc.isGitSyncEnabled()) {
            // 本地仓无 git pull；资源变更由 POST /dgspace/reload 手动触发（见任务调度 bundle.cache 设计）
            return;
        }
        try {
            boolean changed = false;
            if (props.getDgSpace().isPlatformGitConfigured() && svc.pullPlatform()) {
                changed = true;
            }
            if (svc.pullActiveUsers()) {
                changed = true;
            }
            if (changed) {
                svc.reload();
            }
        } catch (Exception e) {
            log.warn("Digital space pull failed: {}", e.getMessage());
        }
    }

    private static int resolveMaxCachedUsers(AgentRTProp props) {
        if (props.getDgSpace().isConfigured()) {
            return props.getDgSpace().getSync().getMaxCachedUsers();
        }
        return props.getAvatar().getMaxCachedUsers();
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
                    var localPath = manager.getLocalPath(userId);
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
