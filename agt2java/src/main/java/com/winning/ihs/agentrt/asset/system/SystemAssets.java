package com.winning.ihs.agentrt.asset.system;

import com.winning.ihs.agentrt.asset.bundle.BundleAssets;
import com.winning.ihs.agentrt.asset.bundle.BundleRef;
import com.winning.ihs.agentrt.asset.bundle.BundleService;
import com.winning.ihs.agentrt.asset.dgspace.DgSpacePaths;
import com.winning.ihs.agentrt.core.config.AgentRTProp;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 系统 bundle（{@code {repo-root}/system/}）加载入口。
 */
public final class SystemAssets {

    public static final String BUNDLE_ID = "system";
    public static final int PRIORITY = 0;

    private SystemAssets() {}

    /** 从配置 {@code agentrt.dgspace.repo-root} + {@code system} 加载；目录不存在时返回 null。 */
    public static BundleAssets load(AgentRTProp props) {
        if (props == null) {
            return null;
        }
        return load(DgSpacePaths.repoRoot(props).resolve("system"));
    }

    /** 从给定 system 根目录加载原始资源快照；目录不存在时返回 null。 */
    public static BundleAssets load(Path systemRoot) {
        if (systemRoot == null || !Files.isDirectory(systemRoot)) {
            return null;
        }
        Path root = systemRoot.toAbsolutePath().normalize();
        return BundleService.load(new BundleRef(root, PRIORITY, BUNDLE_ID));
    }
}
