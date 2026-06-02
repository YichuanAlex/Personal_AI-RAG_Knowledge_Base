package com.winning.ihs.agentrt.core.digitalspace;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.storage.RunDirResolver;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class DigitalSpacePathResolver {
    public static final String AGENT_CONFIG_DIR = ".agent";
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

    public static Path userRepo(Path repoRoot, String userId) {
        return resolveUserRepoPath(repoRoot.resolve("users"), userId);
    }

    public static Path userRepo(AgentRTProp props, String userId) {
        String local = props.getDigitalSpace().getUsers().getLocal();
        Path usersRoot = repoRoot(props).resolve(local != null && !local.isBlank() ? local : "users");
        return resolveUserRepoPath(usersRoot, userId);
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

    /** 优先 {@code user-{usercode}}；兼容旧版 {@code users/{userId}} / {@code users/{usercode}} */
    private static Path resolveUserRepoPath(Path usersRoot, String userId) {
        if (userId == null || userId.isBlank() || "_".equals(userId) || "_placeholder".equals(userId)) {
            return usersRoot.resolve(DigitalSpaceUserResolver.localDirKey(userId)).normalize();
        }
        Path preferred = usersRoot.resolve(DigitalSpaceUserResolver.localDirKey(userId)).normalize();
        if (Files.exists(preferred)) {
            return preferred;
        }
        Path legacyById = usersRoot.resolve(userId.trim()).normalize();
        if (Files.exists(legacyById)) {
            return legacyById;
        }
        String userCode = DigitalSpaceUserResolver.resolveUserCode(userId);
        if (!userCode.equals(userId.trim())) {
            Path legacyByCode = usersRoot.resolve(userCode).normalize();
            if (Files.exists(legacyByCode)) {
                return legacyByCode;
            }
        }
        return preferred;
    }

    /** 用户仓资源根：优先 {@code resource/}，否则仓根（legacy） */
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

    public static Path avatarDir(Path userRepoRoot, String avatarDir) {
        return userRepoRoot.resolve(avatarDir);
    }

    public static Path avatarManifestFile(Path userRepoRoot, String avatarDir) {
        return avatarDir(userRepoRoot, avatarDir)
                .resolve(AGENT_CONFIG_DIR)
                .resolve(AVATAR_MANIFEST_FILE);
    }

    public static Path avatarConfigFile(Path userRepoRoot, String avatarDir) {
        return avatarDir(userRepoRoot, avatarDir)
                .resolve(AGENT_CONFIG_DIR)
                .resolve(avatarDir + ".md");
    }

    public static boolean isHiddenOrResourceDir(String name) {
        return HIDDEN_DIRS.contains(name) || USER_RESOURCE_DIRS.contains(name);
    }
}
