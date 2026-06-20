package com.winning.ihs.agentrt.asset.dgspace;

import com.winning.ihs.agentrt.asset.agent.AgentService;
import com.winning.ihs.agentrt.asset.avatar.AvatarConfigLoader;
import com.winning.ihs.agentrt.asset.avatar.AvatarRegistry;
import com.winning.ihs.agentrt.asset.bundle.RuntimeAssetsLoader;
import com.winning.ihs.agentrt.asset.group.GroupRegistry;
import com.winning.ihs.agentrt.core.config.AgentRTProp;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 指向工作区 {@code agentrt/dgspace} 快照的测试辅助 — 统一路径解析与 props 切换。
 */
public final class DgspaceTestSupport {

    private DgspaceTestSupport() {}

    public static Path repoRoot() {
        String env = System.getenv("AGENTRT_DGSPACE_REPO_ROOT");
        if (env == null || env.isBlank()) {
            env = System.getenv("DSPACE_ROOT");
        }
        if (env != null && !env.isBlank()) {
            return Path.of(env).toAbsolutePath().normalize();
        }
        return Path.of(System.getProperty("user.dir")).resolve("../dgspace").toAbsolutePath().normalize();
    }

    public static boolean isRepoPresent() {
        Path root = repoRoot();
        return Files.isDirectory(root.resolve("system"))
                && Files.isDirectory(root.resolve("agents"))
                && Files.isDirectory(root.resolve("groups"))
                && Files.isDirectory(root.resolve("doppel"));
    }

    /** 绑定真实 dgspace 并预热 catalog / 缓存；{@link #close()} 恢复。 */
    public static Session open() {
        return new Session();
    }

    public static final class Session implements AutoCloseable {

        private final String originalRepoRoot;
        private final String originalRootDir;
        private final String originalSystemUrl;
        private final String originalAgentsUrl;
        private final String originalDoppelBaseUrl;
        private final AgentService previousAgentService;

        private Session() {
            AgentRTProp props = AgentRTProp.INSTANCE;
            originalRepoRoot = props.getDgSpace().getRepoRoot();
            originalRootDir = props.getRootDir();
            originalSystemUrl = props.getDgSpace().getSystem().getUrl();
            originalAgentsUrl = props.getDgSpace().getAgents().getUrl();
            originalDoppelBaseUrl = props.getDgSpace().getDoppel().getBaseUrl();

            props.setRootDir(repoRoot().getParent().toString());
            props.getDgSpace().setRepoRoot(repoRoot().toString());
            props.getDgSpace().getSystem().setLocal("system");
            props.getDgSpace().getAgents().setLocal("agents");
            props.getDgSpace().getDoppel().setLocal("doppel");
            props.getDgSpace().getGroups().setLocal("groups");
            props.getDgSpace().getSystem().setUrl(null);
            props.getDgSpace().getAgents().setUrl(null);
            props.getDgSpace().getDoppel().setBaseUrl(null);

            RuntimeAssetsLoader.invalidateAll();
            GroupRegistry.reload();

            previousAgentService = AgentService.INSTANCE;
            AgentService agentService = new AgentService();
            agentService.invalidateAgentRegistry();
            agentService.listAgents();

            loadDoppelAvatars("admin");
        }

        public DgspaceService service() {
            return DgspaceService.view(AgentRTProp.INSTANCE);
        }

        public AgentService agentService() {
            return AgentService.INSTANCE;
        }

        public static void loadDoppelAvatars(String userCode) {
            Path userRepo = DgSpacePaths.doppelUserRepo(AgentRTProp.INSTANCE, userCode);
            if (!Files.isDirectory(userRepo)) {
                return;
            }
            AvatarRegistry.registerAll(userCode, AvatarConfigLoader.loadAvatars(userRepo, userCode));
        }

        @Override
        public void close() {
            AgentRTProp props = AgentRTProp.INSTANCE;
            props.getDgSpace().setRepoRoot(originalRepoRoot);
            props.setRootDir(originalRootDir);
            props.getDgSpace().getSystem().setUrl(originalSystemUrl);
            props.getDgSpace().getAgents().setUrl(originalAgentsUrl);
            props.getDgSpace().getDoppel().setBaseUrl(originalDoppelBaseUrl);

            RuntimeAssetsLoader.invalidateAll();
            AvatarRegistry.clear();
            GroupRegistry.reload();
            AgentService.INSTANCE = previousAgentService;
            if (AgentService.INSTANCE != null) {
                AgentService.INSTANCE.invalidateAgentRegistry();
            }
        }
    }
}
