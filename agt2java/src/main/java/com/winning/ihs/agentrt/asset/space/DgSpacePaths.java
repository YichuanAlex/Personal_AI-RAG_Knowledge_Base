package com.winning.ihs.agentrt.asset.space;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.storage.RunDirResolver;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class DgSpacePaths {
    public static final String AGENT_CONFIG_DIR = ".agent";
    public static final String AVATAR_PERSON_DIR = "person";
    public static final String AVATAR_AGENT_FILE = "agent.md";
    public static final String AVATAR_SOUL_FILE = "soul.md";
    public static final String AVATAR_USER_FILE = "user.md";
    public static final String AVATAR_RULES_FILE = "rules.md";
    /** v2 分身 bundle 必备四文件（agent 在 .agent/，其余在 person/）。 */
    public static final List<String> AVATAR_REQUIRED_PERSON_FILES =
            List.of(AVATAR_SOUL_FILE, AVATAR_USER_FILE, AVATAR_RULES_FILE);
    /** 用户级共享资源目录：{@code doppel/{userCode}/shared/} */
    public static final String USER_SHARED_DIR = "shared";
    public static final List<String> HIDDEN_DIRS = List.of(".agent", ".git", ".gitkeep", USER_SHARED_DIR);
    public static final List<String> BUNDLE_ASSET_DIRS =
            List.of("skills", "tools", "mcp", "knowledge", "a2ui");

    private DgSpacePaths() {}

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
        return repoRoot(props).resolve("system").normalize();
    }

    /** system 仓下 FS / skill 可浏览的资源子目录（存在则返回）。 */
    public static List<Path> systemFsAssetRoots(AgentRTProp props) {
        Path system = systemRepo(props);
        if (!Files.isDirectory(system)) {
            return List.of();
        }
        List<Path> roots = new ArrayList<>(BUNDLE_ASSET_DIRS.size());
        for (String dir : BUNDLE_ASSET_DIRS) {
            Path candidate = system.resolve(dir);
            if (Files.isDirectory(candidate)) {
                roots.add(candidate);
            }
        }
        return List.copyOf(roots);
    }

    public static Path agentsRepo(AgentRTProp props) {
        String local = props.getDgSpace().getAgents().getLocal();
        return repoRoot(props).resolve(local != null && !local.isBlank() ? local : "agents");
    }

    public static Path doppelRoot(AgentRTProp props) {
        String local = props.getDgSpace().getDoppel().getLocal();
        return repoRoot(props).resolve(local != null && !local.isBlank() ? local : "doppel");
    }

    /** 群组仓根：{@code {repo}/groups/}（与 system/agents/doppel 并列）。 */
    public static Path groupsRepo(AgentRTProp props) {
        String local = props.getDgSpace().getGroups().getLocal();
        return repoRoot(props).resolve(local != null && !local.isBlank() ? local : "groups");
    }

    public static Path contentRoot(AgentRTProp props, ContentKind kind, String userId) {
        return switch (kind) {
            case SYSTEM -> systemRepo(props);
            case AGENTS -> agentsRepo(props);
            case DOPPEL -> doppelUserRepo(props, userId);
            case GROUP -> groupsRepo(props);
        };
    }

    /** @deprecated 使用 {@link #contentRoot(AgentRTProp, ContentKind, String)} */
    @Deprecated
    public static Path repoRoot(AgentRTProp props, ContentKind kind, String userId) {
        return contentRoot(props, kind, userId);
    }

    /** 单个群组目录：{@code groups/{groupId}/}。 */
    public static Path groupDir(Path groupsRoot, String groupId) {
        return groupsRoot.resolve(groupId);
    }

    /** 群组 v2.1 bundle：{@code groups/{groupId}/.agent/group.md}。 */
    public static Path groupBundleFile(Path groupDir) {
        return groupDir.resolve(AGENT_CONFIG_DIR).resolve("group.md");
    }

    /** 群组 v2.1 受保护 bundle 根：{@code groups/{groupId}/.agent/}。 */
    public static Path groupAgentDir(Path groupDir) {
        return groupDir.resolve(AGENT_CONFIG_DIR);
    }

    /** 旧式群组定义：{@code groups/{groupId}/group.yaml}。 */
    public static Path groupLegacyConfigFile(Path groupDir) {
        return groupDir.resolve("group.yaml");
    }

    /** {@code doppel/{userCode}/} — 目录名为裸 userCode，无 {@code user-} 前缀。 */
    public static Path doppelUserRepo(AgentRTProp props, String userId) {
        return doppelUserRepo(doppelRoot(props), userId);
    }

    public static Path doppelUserRepo(Path doppelRoot, String userId) {
        if (userId == null || userId.isBlank() || "_".equals(userId) || "_placeholder".equals(userId)) {
            return doppelRoot;
        }
        return doppelRoot.resolve(UserCodeResolver.localDirKey(userId)).normalize();
    }

    public static Path agentDotAgentDir(AgentRTProp props, String agentId) {
        return agentDir(agentsRepo(props), agentId).resolve(AGENT_CONFIG_DIR);
    }

    public static Path avatarDotAgentDir(Path doppelUserRepo, String avatarId) {
        return avatarDir(doppelUserRepo, avatarId).resolve(AGENT_CONFIG_DIR);
    }

    /** 用户仓内 {@code shared/} 路径（各分身共享的用户级资源包）。 */
    public static Path userSharedDir(Path userRepo) {
        return userRepo.resolve(USER_SHARED_DIR).normalize();
    }

    /**
     * 扫描根下可选 {@code shared/} 子目录（如 {@code .agent/shared/}）；不存在时返回 null。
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

    public static Path avatarAgentFile(Path doppelUserRepo, String avatarDir) {
        return avatarDir(doppelUserRepo, avatarDir)
                .resolve(AGENT_CONFIG_DIR)
                .resolve(AVATAR_AGENT_FILE);
    }

    public static Path avatarPersonFile(Path doppelUserRepo, String avatarDir, String fileName) {
        return avatarDir(doppelUserRepo, avatarDir)
                .resolve(AGENT_CONFIG_DIR)
                .resolve(AVATAR_PERSON_DIR)
                .resolve(fileName);
    }

    public static boolean isHiddenOrSharedDir(String name) {
        return HIDDEN_DIRS.contains(name) || BUNDLE_ASSET_DIRS.contains(name);
    }

    /**
     * 数字空间 FS 浏览只读根：system / agents / doppel / groups / 当前用户 doppel 子仓 / repo 顶。
     * 供 list/read/glob 访问 {@code dspace/agents} 等会话工作区外的四仓目录（仍禁 .agent 直读）。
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
        Path groups = groupsRepo(props);
        if (Files.isDirectory(groups)) {
            roots.add(groups);
        }
        if (userId != null && !userId.isBlank()) {
            Path userRepo = doppelUserRepo(props, userId);
            if (Files.isDirectory(userRepo)) {
                roots.add(userRepo);
            }
        }
        return List.copyOf(roots);
    }

    /** 扫描目录下的子目录名。 */
    public static List<String> listChildDirNames(Path root, boolean skipHidden) {
        if (root == null || !Files.isDirectory(root)) {
            return List.of();
        }
        List<String> names = new ArrayList<>();
        try (var stream = Files.list(root)) {
            for (Path child : stream.filter(Files::isDirectory).sorted().toList()) {
                String name = child.getFileName().toString();
                if (skipHidden && isHiddenOrSharedDir(name)) {
                    continue;
                }
                names.add(name);
            }
        } catch (IOException ignored) {
            return List.of();
        }
        return List.copyOf(names);
    }
}
