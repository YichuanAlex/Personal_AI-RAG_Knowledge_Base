package com.winning.ihs.agentrt.core.bundle;

import com.winning.ihs.agentrt.base.service.AgentService;
import com.winning.ihs.agentrt.core.avatar.AvatarBundleManager;
import com.winning.ihs.agentrt.core.avatar.AvatarCacheManager;
import com.winning.ihs.agentrt.core.avatar.AvatarService;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.AvatarConfig;
import com.winning.ihs.agentrt.core.config.BundleConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.IntervalTask;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.springframework.stereotype.Component;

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
        long intervalMs = Math.max(30_000L, AgentRTProp.INSTANCE.getAvatar().getPullInterval() * 1000L);
        long initialDelayMs = 10_000L;
        registrar.addFixedDelayTask(new IntervalTask(this::tick, intervalMs, initialDelayMs));
        long gitBundles = AgentRTProp.INSTANCE.getBundles().stream().filter(BundleConfig::hasGit).count();
        log.info("Bundle pull scheduler started (intervalMs={}, initialDelayMs={}, gitBundles={})",
                intervalMs, initialDelayMs, gitBundles);
    }

    void tick() {
        try {
            pullCachedAvatarBundles();
            pullAgentBundles();
            AvatarConfig avatar = AgentRTProp.INSTANCE.getAvatar();
            AvatarCacheManager.evictLRU(avatar.getMaxCachedUsers());
        } catch (Exception e) {
            log.error("Bundle pull scheduler tick failed: {}", e.getMessage());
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
        BundleLoader loader = BundleLoader.INSTANCE;
        if (loader == null) return;
        for (BundleConfig config : AgentRTProp.INSTANCE.getBundles()) {
            if (config.isEnabled()) {
                loader.reloadBundle(config.getId());
            }
        }
        if (AgentService.INSTANCE != null) {
            AgentService.INSTANCE.getAgentRegistry().clear();
            AgentService.INSTANCE.listAgents();
        }
    }
}