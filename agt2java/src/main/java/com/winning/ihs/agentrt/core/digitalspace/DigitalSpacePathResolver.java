package com.winning.ihs.agentrt.core.digitalspace;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.storage.RunDirResolver;
import java.nio.file.Path;
import java.util.List;

public final class DigitalSpacePathResolver {
    public static final String AGENT_CONFIG_DIR = ".agent";
    public static final List<String> HIDDEN_DIRS = List.of(".agent", ".git", ".gitkeep");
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
        return repoRoot.resolve("users").resolve(userId);
    }

    public static Path userRepo(AgentRTProp props, String userId) {
        String local = props.getDigitalSpace().getUsers().getLocal();
        Path usersRoot = repoRoot(props).resolve(local != null && !local.isBlank() ? local : "users");
        return usersRoot.resolve(userId);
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

    public static Path avatarConfigFile(Path userRepoRoot, String avatarDir) {
        return avatarDir(userRepoRoot, avatarDir)
                .resolve(AGENT_CONFIG_DIR)
                .resolve(avatarDir + ".md");
    }

    public static boolean isHiddenOrResourceDir(String name) {
        return HIDDEN_DIRS.contains(name) || USER_RESOURCE_DIRS.contains(name);
    }
}
