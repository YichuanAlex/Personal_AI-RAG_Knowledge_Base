package com.winning.ihs.agentrt.core.digitalspace;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.AvatarConfig;
import com.winning.ihs.agentrt.core.config.BundleConfig;
import com.winning.ihs.agentrt.core.config.BundleGitConfig;
import com.winning.ihs.agentrt.core.config.DigitalSpaceConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.List;

/**
 * 将旧 {@code bundles} / {@code avatar} 配置映射到 {@code digital_space}，供过渡期启动与扫描使用。
 */
public final class DigitalSpaceLegacyBridge {

    private static final Logger log = LoggerFactory.getLogger(DigitalSpaceLegacyBridge.class);
    private static final String AVATAR_BUNDLES_DIR = "avatar-bundles";

    private DigitalSpaceLegacyBridge() {}

    /**
     * 当 YAML 未配置 {@code digital_space} 时，从 legacy 段填充 agents / users / sync / auth / repo_root。
     * 已配置则立即返回。
     */
    public static void apply(AgentRTProp props) {
        DigitalSpaceConfig ds = props.getDigitalSpace();
        if (ds.isConfigured()) {
            return;
        }

        List<BundleConfig> bundles = props.getBundles();
        AvatarConfig avatar = props.getAvatar();

        if (bundles != null && !bundles.isEmpty()) {
            BundleConfig first = bundles.get(0);
            if (first.hasGit()) {
                BundleGitConfig git = first.getGit();
                ds.getAgents().setEnabled(first.isEnabled());
                ds.getAgents().setUrl(git.getUrl());
                ds.getAgents().setBranch(git.getBranch());
                log.warn("digital_space not configured; mapped bundles[0].git -> digital_space.repos.agents");
            }
        }

        if (avatar != null && avatar.isConfigured()) {
            ds.getDoppel().setEnabled(true);
            ds.getDoppel().setBaseUrl(avatar.getRepoBaseUrl());
            ds.getSync().setCacheTtl(avatar.getCacheTtl());
            ds.getSync().setMaxCachedUsers(avatar.getMaxCachedUsers());
            ds.getSync().setPullInterval(avatar.getPullInterval());
            ds.setAuth(avatar.getAuth());
            String inferredRoot = inferRepoRootFromCacheDir(avatar.getCacheDir());
            if (inferredRoot != null) {
                ds.setRepoRoot(inferredRoot);
            }
            log.warn("digital_space not configured; mapped avatar -> digital_space.repos.doppel");
        }
    }

    /**
     * 从旧 {@code avatar.cache_dir} 推断 {@code digital_space.repo_root}。
     * <ul>
     *   <li>{@code {parent}/.run/avatar-bundles} → {@code {parent}/.run/avatar-spaces/repos}</li>
     *   <li>{@code {root}/avatar-bundles} → {@code avatar-spaces/repos}（相对 deployment 根）</li>
     * </ul>
     */
    public static String inferRepoRootFromCacheDir(String cacheDir) {
        if (cacheDir == null || cacheDir.isBlank()) {
            return null;
        }
        Path path = Path.of(cacheDir.trim()).normalize();
        Path name = path.getFileName();
        if (name == null || !AVATAR_BUNDLES_DIR.equals(name.toString())) {
            return null;
        }
        Path parent = path.getParent();
        if (parent == null) {
            return "avatar-spaces/repos";
        }
        Path parentName = parent.getFileName();
        if (parentName != null && ".run".equals(parentName.toString())) {
            return parent.resolve("avatar-spaces").resolve("repos").toString().replace('\\', '/');
        }
        return "avatar-spaces/repos";
    }
}
