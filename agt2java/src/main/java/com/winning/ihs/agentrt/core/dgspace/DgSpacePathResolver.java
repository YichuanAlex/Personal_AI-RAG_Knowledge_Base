package com.winning.ihs.agentrt.core.dgspace;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.storage.RunDirResolver;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class DgSpacePathResolver {
    public static final String AGENT_CONFIG_DIR = ".agent";
    public static final String AVATAR_PERSON_DIR = "person";
    public static final String AVATAR_MANIFEST_FILE = "manifest.yaml";
    /** 用户级共享资源目录：{@code doppel/{userCode}/shared/} */
    public static final String USER_SHARED_DIR = "shared";
    public static final List<String> HIDDEN_DIRS = List.of(".agent", ".git", ".gitkeep", USER_SHARED_DIR);
    public static final List<String> BUNDLE_ASSET_DIRS =
            List.of("skills", "tools", "mcp", "knowledge", "a2ui");

    private DgSpacePathResolver() {}

    public static Path repoRoot(AgentRTProp props) {
        String configured = props.getDgSpace().getRepoRoot();
        if (configured == null || configured.isBlank()) {
            configured = "avatar-spaces/repos";
        }
        Path p = Path.of(configured);
        if (p.isAbsolute()) return p.normalize();
        return RunDirResolver.resolveRootDir(props).resolve(configured).normalize();
    }

    public static Path systemRepo(AgentRTProp props) {
        String local = props.getDgSpace().getSystem().getLocal();
        return repoRoot(props).resolve(local != null && !local.isBlank() ? local : "system");
    }

    public static Path agentsRepo(AgentRTProp props) {
        String local = props.getDgSpace().getAgents().getLocal();
        return repoRoot(props).resolve(local != null && !local.isBlank() ? local : "agents");
    }

    public static Path doppelRoot(AgentRTProp props) {
        String local = props.getDgSpace().getDoppel().getLocal();
        return repoRoot(props).resolve(local != null && !local.isBlank() ? local : "doppel");
    }

    /** {@code doppel/{userCode}/} — 目录名为裸 userCode，无 {@code user-} 前缀 */
    public static Path doppelUserRepo(AgentRTProp props, String userId) {
        return doppelUserRepo(doppelRoot(props), userId);
    }

    public static Path doppelUserRepo(Path doppelRoot, String userId) {
        if (userId == null || userId.isBlank() || "_".equals(userId) || "_placeholder".equals(userId)) {
            return doppelRoot;
        }
        return doppelRoot.resolve(DgSpaceUserResolver.localDirKey(userId)).normalize();
    }

    public static Path agentDotAgentDir(AgentRTProp props, String agentId) {
        return agentDir(agentsRepo(props), agentId).resolve(AGENT_CONFIG_DIR);
    }

    public static Path avatarDotAgentDir(Path doppelUserRepo, String avatarId) {
        return avatarDir(doppelUserRepo, avatarId).resolve(AGENT_CONFIG_DIR);
    }

    /** system 仓下的 skills/tools/mcp 等结构化资源根（供 fs 读 skill 引用文件） */
    public static List<Path> systemBundleRefs(AgentRTProp props) {
        Path system = systemRepo(props);
        List<Path> roots = new ArrayList<>();
        for (String dirName : BUNDLE_ASSET_DIRS) {
            Path dir = system.resolve(dirName).toAbsolutePath().normalize();
            if (Files.isDirectory(dir)) {
                roots.add(dir);
            }
        }
        return List.copyOf(roots);
    }

    /** 用户仓内 {@code shared/} 路径（各分身共享的用户级资源包） */
    public static Path userSharedDir(Path userRepo) {
        return userRepo.resolve(USER_SHARED_DIR).normalize();
    }

    /**
        * 扫描根下可选 {@code shared/} 子目录（如 {@code .agent/shared/}）；不存在时返回 null
     */
    public static Path nestedSharedDir(Path scanRoot) {
        Path nested = scanRoot.resolve(USER_SHARED_DIR).normalize();
        return Files.isDirectory(nested) ? nested : null;
    }

    public static Path agentDir(Path agentsRoot, String agentId) {
        return agentsRoot.resolve(agentId);
    }

    public static Path agentConfigFile(Path agentsRoot, String agentId) {
        return agentDir(agentsRoot, agentId)
                .resolve(AGENT_CONFIG_DIR)
                .resolve(agentId + ".md");
    }

    public static Path avatarDir(Path doppelUserRepo, String avatarDir) {
        return doppelUserRepo.resolve(avatarDir);
    }

    public static Path avatarManifestFile(Path doppelUserRepo, String avatarDir) {
        return avatarDir(doppelUserRepo, avatarDir)
                .resolve(AGENT_CONFIG_DIR)
                .resolve(AVATAR_PERSON_DIR)
                .resolve(AVATAR_MANIFEST_FILE);
    }

    public static Path avatarConfigFile(Path doppelUserRepo, String avatarDir) {
        return avatarDir(doppelUserRepo, avatarDir)
                .resolve(AGENT_CONFIG_DIR)
                .resolve(avatarDir + ".md");
    }

    public static boolean isHiddenOrSharedDir(String name) {
        return HIDDEN_DIRS.contains(name) || BUNDLE_ASSET_DIRS.contains(name);
    }

    /**
        * 数字空间 FS 浏览只读根：agents / system / doppel / 当前用户 doppel 子仓 / repo 顶
        * 供 list/read/glob 访问 {@code dspace/agents} 等会话工作区外的三仓目录（仍禁 .agent 直读）
     */
    public static List<Path> fsBrowseReadRoots(AgentRTProp props, String userId) {
        if (props == null) {
            return List.of();
        }
        String configured = props.getDgSpace().getRepoRoot();
        if (configured == null || configured.isBlank()) {
            return List.of();
        }
        List<Path> roots = new ArrayList<>();
        Path repo = repoRoot(props);
        if (Files.isDirectory(repo)) {
            roots.add(repo);
        }
        Path agents = agentsRepo(props);
        if (Files.isDirectory(agents)) {
            roots.add(agents);
        }
        Path system = systemRepo(props);
        if (Files.isDirectory(system)) {
            roots.add(system);
        }
        Path doppel = doppelRoot(props);
        if (Files.isDirectory(doppel)) {
            roots.add(doppel);
        }
        if (userId != null && !userId.isBlank()) {
            Path userRepo = doppelUserRepo(props, userId);
            if (Files.isDirectory(userRepo)) {
                roots.add(userRepo);
            }
        }
        return List.copyOf(roots);
    }
}
