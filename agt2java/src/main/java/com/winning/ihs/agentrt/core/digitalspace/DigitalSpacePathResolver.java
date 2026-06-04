package com.winning.ihs.agentrt.core.digitalspace;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.storage.RunDirResolver;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class DigitalSpacePathResolver {
    public static final String AGENT_CONFIG_DIR = ".agent";
    public static final String AVATAR_PERSON_DIR = "person";
    public static final String AVATAR_MANIFEST_FILE = "manifest.yaml";
    public static final String USER_RESOURCE_DIR = "resource";
    public static final List<String> HIDDEN_DIRS = List.of(".agent", ".git", ".gitkeep", USER_RESOURCE_DIR);
    public static final List<String> USER_RESOURCE_DIRS =
            List.of("skills", "tools", "mcp", "knowledge", "a2ui");

    private DigitalSpacePathResolver() {}

    public static Path repoRoot(AgentRTProp props) {
        String configured = props.getDigitalSpace().getRepoRoot();
        if (configured == null || configured.isBlank()) {
            configured = "avatar-spaces/repos";
        }
        Path p = Path.of(configured);
        if (p.isAbsolute()) return p.normalize();
        return RunDirResolver.resolveRootDir(props).resolve(configured).normalize();
    }

    public static Path systemRepo(AgentRTProp props) {
        String local = props.getDigitalSpace().getSystem().getLocal();
        return repoRoot(props).resolve(local != null && !local.isBlank() ? local : "system");
    }

    public static Path agentsRepo(AgentRTProp props) {
        String local = props.getDigitalSpace().getAgents().getLocal();
        return repoRoot(props).resolve(local != null && !local.isBlank() ? local : "agents");
    }

    public static Path doppelRoot(AgentRTProp props) {
        String local = props.getDigitalSpace().getDoppel().getLocal();
        return repoRoot(props).resolve(local != null && !local.isBlank() ? local : "doppel");
    }

    /** {@code doppel/{userCode}/} — 目录名为裸 userCode，无 {@code user-} 前缀。 */
    public static Path doppelUserRepo(AgentRTProp props, String userId) {
        return doppelUserRepo(doppelRoot(props), userId);
    }

    public static Path doppelUserRepo(Path doppelRoot, String userId) {
        if (userId == null || userId.isBlank() || "_".equals(userId) || "_placeholder".equals(userId)) {
            return doppelRoot;
        }
        return doppelRoot.resolve(DigitalSpaceUserResolver.localDirKey(userId)).normalize();
    }

    public static Path agentDotAgentDir(AgentRTProp props, String agentId) {
        return agentDir(agentsRepo(props), agentId).resolve(AGENT_CONFIG_DIR);
    }

    public static Path avatarDotAgentDir(Path doppelUserRepo, String avatarId) {
        return avatarDir(doppelUserRepo, avatarId).resolve(AGENT_CONFIG_DIR);
    }

    /** system 仓下的 skills/tools/mcp 等结构化资源根（供 fs 读 skill 引用文件） */
    public static List<Path> systemResourceRoots(AgentRTProp props) {
        Path system = systemRepo(props);
        List<Path> roots = new ArrayList<>();
        for (String dirName : USER_RESOURCE_DIRS) {
            Path dir = system.resolve(dirName).toAbsolutePath().normalize();
            if (Files.isDirectory(dir)) {
                roots.add(dir);
            }
        }
        return List.copyOf(roots);
    }

    /**
     * 用户/分身仓内可选 {@code resource/} 子目录；若不存在则返回仓根（兼容旧布局）。
     */
    public static Path resolveResourceRoot(Path repoRoot) {
        Path nested = repoRoot.resolve(USER_RESOURCE_DIR);
        if (Files.isDirectory(nested)) {
            return nested;
        }
        return repoRoot;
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

    public static boolean isHiddenOrResourceDir(String name) {
        return HIDDEN_DIRS.contains(name) || USER_RESOURCE_DIRS.contains(name);
    }

    /**
     * 数字空间 FS 浏览只读根：agents / system / doppel / 当前用户 doppel 子仓 / repo 顶。
     * 供 list/read/glob 访问 {@code dspace/agents} 等会话工作区外的三仓目录（仍禁 .agent 直读）。
     */
    public static List<Path> fsBrowseReadRoots(AgentRTProp props, String userId) {
        if (props == null) {
            return List.of();
        }
        String configured = props.getDigitalSpace().getRepoRoot();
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
