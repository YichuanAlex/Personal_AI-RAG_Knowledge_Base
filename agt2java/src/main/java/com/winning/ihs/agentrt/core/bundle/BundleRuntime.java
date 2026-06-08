package com.winning.ihs.agentrt.core.bundle;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.DgSpaceConfig;
import com.winning.ihs.agentrt.core.dgspace.DgSpacePathResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.nio.file.Files;

/**
    * 数字空间路径与启用检测；运行时资源由 {@link BundleScopeService} 按会话 Scope 加载
 */
@Service
public class BundleRuntime {

    public static volatile BundleRuntime INSTANCE;

    private static final Logger log = LoggerFactory.getLogger(BundleRuntime.class);

    public BundleRuntime() {
        INSTANCE = this;
    }

    public static boolean isDgSpaceEnabled() {
        DgSpaceConfig cfg = AgentRTProp.INSTANCE.getDgSpace();
        if (cfg.isConfigured()) {
            return true;
        }
        String repoRoot = cfg.getRepoRoot();
        if (repoRoot == null || repoRoot.isBlank()) {
            return false;
        }
        return Files.isDirectory(DgSpacePathResolver.repoRoot(AgentRTProp.INSTANCE));
    }

    public void invalidateCache() {
        if (BundleScopeService.INSTANCE != null) {
            BundleScopeService.INSTANCE.invalidateAll();
        }
    }

    public void invalidateUser(String userId) {
        if (userId == null || userId.isBlank() || BundleScopeService.INSTANCE == null) {
            return;
        }
        String userCode = com.winning.ihs.agentrt.core.dgspace.DgSpaceUserResolver.resolveUserCode(userId);
        BundleScopeService.INSTANCE.invalidateForUserCode(userCode);
    }
}
