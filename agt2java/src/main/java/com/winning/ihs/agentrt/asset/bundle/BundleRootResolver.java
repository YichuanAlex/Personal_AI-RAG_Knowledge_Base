package com.winning.ihs.agentrt.asset.bundle;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.avatar.AvatarInfo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.asset.space.DgSpacePaths;
import com.winning.ihs.agentrt.asset.space.WorkspaceRef;
import com.winning.ihs.agentrt.asset.space.UserCodeResolver;
import com.winning.ihs.agentrt.asset.group.GroupSeatScope;
import com.winning.ihs.agentrt.asset.system.SystemAssets;
import com.winning.ihs.agentrt.core.memory.MemoryWorkspaceScope;
import com.winning.ihs.agentrt.core.project.Instance;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 静态 bundle 根解析 — system / agents / doppel；群组 bundle 由 {@link GroupSeatScope} 会话追加。 */
public final class BundleRootResolver {

    public static final int PRIORITY_DOPPEL = 1;

    private BundleRootResolver() {}

    public static List<BundleRef> resolveBundleRefs(String agentId, String userCode, String avatarId) {
        AgentRTProp props = AgentRTProp.INSTANCE;
        List<BundleRef> roots = new ArrayList<>();
        addSystemBundleRefIfPresent(props, roots);
        if (agentId != null && !agentId.isBlank()) {
            Path dotAgent = DgSpacePaths.agentDotAgentDir(props, agentId.trim());
            if (Files.isDirectory(dotAgent)) {
                roots.add(new BundleRef(dotAgent, SystemAssets.PRIORITY, "agent-" + agentId.trim()));
            }
        }
        if (userCode != null && !userCode.isBlank()) {
            String code = userCode.trim();
            Path userRepo = DgSpacePaths.doppelUserRepo(props, code);
            Path userShared = DgSpacePaths.userSharedDir(userRepo);
            if (Files.isDirectory(userShared)) {
                roots.add(new BundleRef(userShared, PRIORITY_DOPPEL, "doppel-shared-" + code));
            }
            if (avatarId != null && !avatarId.isBlank()) {
                Path avatarAgent = DgSpacePaths.avatarDotAgentDir(userRepo, avatarId.trim());
                if (Files.isDirectory(avatarAgent)) {
                    roots.add(new BundleRef(avatarAgent, PRIORITY_DOPPEL, "doppel-avatar-" + avatarId.trim()));
                }
            }
        }
        return List.copyOf(roots);
    }

    public static List<BundleRef> resolveBundleRefsForRequest() {
        WorkspaceRef ref = RequestCtx.currentDgSpaceRef();
        String agentId = null;
        String userCode = null;
        String avatarId = null;

        if (ref != null) {
            if (ref.agentDirId() != null && !ref.agentDirId().isBlank()) {
                agentId = ref.agentDirId().trim();
            }
            if (ref.avatarDir() != null && !ref.avatarDir().isBlank()) {
                avatarId = ref.avatarDir().trim();
            }
            if (ref.ownerUserId() != null && !ref.ownerUserId().isBlank()) {
                userCode = UserCodeResolver.resolveUserCode(ref.ownerUserId());
            }
        }
        if (userCode == null || userCode.isBlank()) {
            String userId = RequestCtx.currentUserId();
            if (userId != null && !userId.isBlank()) {
                userCode = UserCodeResolver.resolveUserCode(userId);
            }
        }
        return resolveBundleRefs(agentId, userCode, avatarId);
    }

    public static List<BundleRef> resolveAllBundleRefs() throws IOException {
        return resolveCatalogBundleRefs(null);
    }

    /**
     * 管理页 catalog：system + 全部 agent/group；doppel 按 userCode 过滤（null 则全部用户）。
     */
    public static List<BundleRef> resolveCatalogBundleRefs(String userCode) throws IOException {
        AgentRTProp props = AgentRTProp.INSTANCE;
        List<BundleRef> roots = new ArrayList<>();
        addSystemBundleRefIfPresent(props, roots);
        appendAllAgentRoots(props, roots);
        appendAllGroupRoots(props, roots);
        if (userCode != null && !userCode.isBlank()) {
            appendDoppelRootsForUser(props, userCode.trim(), roots);
        } else {
            appendAllDoppelRoots(props, roots);
        }
        return List.copyOf(roots);
    }

    public static List<BundleRef> resolveBundleRefsForAgentInfo(AgentInfo agent, String userId) {
        if (agent == null) {
            return resolveBundleRefs(null, null, null);
        }
        AvatarInfo avatar = AvatarInfo.fromAgentInfo(agent);
        if (avatar != null) {
            String avatarDir = avatar.getAvatarDir();
            if (avatarDir == null) {
                avatarDir = avatar.getInstanceId();
            }
            String resolvedUserId = avatar.getUserId() != null && !avatar.getUserId().isBlank()
                    ? avatar.getUserId() : userId;
            String userCode = resolvedUserId != null && !resolvedUserId.isBlank()
                    ? UserCodeResolver.resolveUserCode(resolvedUserId)
                    : null;
            return resolveBundleRefs(null, userCode, avatarDir);
        }
        return resolveBundleRefsForAgent(agent);
    }

    public static List<BundleRef> resolveBundleRefsForAgent(AgentInfo agent) {
        if (agent == null) {
            return resolveBundleRefs(null, null, null);
        }
        Map<String, Object> opts = agent.getOptions();
        String agentDirId = null;
        if (opts != null) {
            Object dirId = opts.get(MemoryWorkspaceScope.OPTION_DGSPACE_AGENT_ID);
            if (dirId instanceof String s && !s.isBlank()) {
                agentDirId = s.trim();
            }
        }
        if (agentDirId == null || agentDirId.isBlank()) {
            agentDirId = agent.getName();
        }
        return resolveBundleRefs(agentDirId, null, null);
    }

    /** agent 自有 bundle 根（{@code agents/{id}/.agent/} 或 avatar {@code .agent/}），不含 system / shared。 */
    public static Optional<BundleRef> resolveOwnBundleRef(AgentInfo agent) {
        if (agent == null) {
            return Optional.empty();
        }
        AgentRTProp props = AgentRTProp.INSTANCE;
        AvatarInfo avatar = AvatarInfo.fromAgentInfo(agent);
        if (avatar != null) {
            String userId = avatar.getUserId();
            if (userId == null || userId.isBlank()) {
                return Optional.empty();
            }
            String avatarDir = avatar.getAvatarDir();
            if (avatarDir == null || avatarDir.isBlank()) {
                avatarDir = avatar.getInstanceId();
            }
            if (avatarDir == null || avatarDir.isBlank()) {
                avatarDir = agent.getName();
            }
            Path dotAgent = DgSpacePaths.avatarDotAgentDir(
                    DgSpacePaths.doppelUserRepo(props, userId), avatarDir);
            if (Files.isDirectory(dotAgent)) {
                return Optional.of(new BundleRef(dotAgent, PRIORITY_DOPPEL, "doppel-avatar-" + avatarDir));
            }
            return Optional.empty();
        }
        Map<String, Object> opts = agent.getOptions();
        String agentDirId = null;
        if (opts != null) {
            Object dirId = opts.get(MemoryWorkspaceScope.OPTION_DGSPACE_AGENT_ID);
            if (dirId instanceof String s && !s.isBlank()) {
                agentDirId = s.trim();
            }
        }
        if (agentDirId == null || agentDirId.isBlank()) {
            agentDirId = agent.getName();
        }
        Path dotAgent = DgSpacePaths.agentDotAgentDir(props, agentDirId);
        if (Files.isDirectory(dotAgent)) {
            return Optional.of(new BundleRef(dotAgent, SystemAssets.PRIORITY, "agent-" + agentDirId));
        }
        return Optional.empty();
    }

    public static List<BundleRef> resolveDoppelUserBundleRefs(String userId) throws IOException {
        AgentRTProp props = AgentRTProp.INSTANCE;
        List<BundleRef> roots = new ArrayList<>();
        addSystemBundleRefIfPresent(props, roots);
        String userCode = UserCodeResolver.resolveUserCode(userId);
        Path userRepo = DgSpacePaths.doppelUserRepo(props, userCode);
        if (!Files.isDirectory(userRepo)) {
            return List.copyOf(roots);
        }
        Path userShared = DgSpacePaths.userSharedDir(userRepo);
        if (Files.isDirectory(userShared)) {
            roots.add(new BundleRef(userShared, PRIORITY_DOPPEL, "doppel-shared-" + userCode));
        }
        try (var stream = Files.list(userRepo)) {
            for (Path dir : stream.filter(Files::isDirectory).sorted().toList()) {
                String dirName = dir.getFileName().toString();
                if (DgSpacePaths.isHiddenOrSharedDir(dirName)) {
                    continue;
                }
                Path avatarAgent = dir.resolve(DgSpacePaths.AGENT_CONFIG_DIR);
                if (Files.isDirectory(avatarAgent)) {
                    roots.add(new BundleRef(avatarAgent, PRIORITY_DOPPEL, "doppel-avatar-" + dirName));
                }
            }
        }
        return List.copyOf(roots);
    }

    /** 工作空间 materialsRoot（非资源扫描，供 cwd / fs 绑定）。 */
    public static Optional<WorkspaceRef> resolveWorkspace(AgentInfo agent, String userId) {
        if (agent == null || !AgentRTProp.INSTANCE.getDgSpace().isConfigured()) {
            return Optional.empty();
        }
        if (AvatarInfo.isAvatar(agent)) {
            return resolveAvatarWorkspace(agent, userId);
        }
        return resolveAgentWorkspace(agent);
    }

    private static void appendAllAgentRoots(AgentRTProp props, List<BundleRef> roots) throws IOException {
        Path agentsRoot = DgSpacePaths.agentsRepo(props);
        if (!Files.isDirectory(agentsRoot)) {
            return;
        }
        try (var stream = Files.list(agentsRoot)) {
            for (Path agentDir : stream.filter(Files::isDirectory).sorted().toList()) {
                String agentId = agentDir.getFileName().toString();
                if (agentId.startsWith(".")) {
                    continue;
                }
                Path dotAgent = agentDir.resolve(DgSpacePaths.AGENT_CONFIG_DIR);
                if (Files.isDirectory(dotAgent)) {
                    roots.add(new BundleRef(dotAgent, SystemAssets.PRIORITY, "agent-" + agentId));
                }
            }
        }
    }

    private static void appendDoppelRootsForUser(AgentRTProp props, String userCode, List<BundleRef> roots)
            throws IOException {
        Path userRepo = DgSpacePaths.doppelUserRepo(props, userCode);
        if (!Files.isDirectory(userRepo)) {
            return;
        }
        Path userShared = DgSpacePaths.userSharedDir(userRepo);
        if (Files.isDirectory(userShared)) {
            roots.add(new BundleRef(userShared, PRIORITY_DOPPEL, "doppel-shared-" + userCode));
        }
        try (var stream = Files.list(userRepo)) {
            for (Path avatarDir : stream.filter(Files::isDirectory).sorted().toList()) {
                String avatarId = avatarDir.getFileName().toString();
                if (DgSpacePaths.isHiddenOrSharedDir(avatarId)) {
                    continue;
                }
                Path avatarAgent = avatarDir.resolve(DgSpacePaths.AGENT_CONFIG_DIR);
                if (Files.isDirectory(avatarAgent)) {
                    roots.add(new BundleRef(avatarAgent, PRIORITY_DOPPEL, "doppel-avatar-" + avatarId));
                }
            }
        }
    }

    private static void appendAllDoppelRoots(AgentRTProp props, List<BundleRef> roots) throws IOException {
        Path doppelRoot = DgSpacePaths.doppelRoot(props);
        if (!Files.isDirectory(doppelRoot)) {
            return;
        }
        try (var stream = Files.list(doppelRoot)) {
            for (Path userDir : stream.filter(Files::isDirectory).sorted().toList()) {
                String dirName = userDir.getFileName().toString();
                if (dirName.startsWith(".")) {
                    continue;
                }
                String userCode = UserCodeResolver.userCodeFromRepoDirName(dirName);
                Path userShared = DgSpacePaths.userSharedDir(userDir);
                if (Files.isDirectory(userShared)) {
                    roots.add(new BundleRef(userShared, PRIORITY_DOPPEL, "doppel-shared-" + userCode));
                }
                try (var avatarStream = Files.list(userDir)) {
                    for (Path avatarDir : avatarStream.filter(Files::isDirectory).sorted().toList()) {
                        String avatarId = avatarDir.getFileName().toString();
                        if (DgSpacePaths.isHiddenOrSharedDir(avatarId)) {
                            continue;
                        }
                        Path avatarAgent = avatarDir.resolve(DgSpacePaths.AGENT_CONFIG_DIR);
                        if (Files.isDirectory(avatarAgent)) {
                            roots.add(new BundleRef(avatarAgent, PRIORITY_DOPPEL, "doppel-avatar-" + avatarId));
                        }
                    }
                }
            }
        }
    }

    private static void appendAllGroupRoots(AgentRTProp props, List<BundleRef> roots) throws IOException {
        Path groupsRoot = DgSpacePaths.groupsRepo(props);
        if (!Files.isDirectory(groupsRoot)) {
            return;
        }
        try (var stream = Files.list(groupsRoot)) {
            for (Path groupDir : stream.filter(Files::isDirectory).sorted().toList()) {
                String groupId = groupDir.getFileName().toString();
                if (groupId.startsWith(".")) {
                    continue;
                }
                Path dotAgent = DgSpacePaths.groupAgentDir(groupDir);
                if (Files.isDirectory(dotAgent)) {
                    roots.add(new BundleRef(dotAgent, GroupSeatScope.PRIORITY_GROUP, "group-" + groupId));
                }
            }
        }
    }

    private static Optional<WorkspaceRef> resolveAgentWorkspace(AgentInfo agent) {
        Map<String, Object> opts = agent.getOptions();
        String agentDirId = null;
        Path materialsRoot = null;

        if (opts != null) {
            Object rootVal = opts.get("workspace_root");
            if (rootVal instanceof String s && !s.isBlank()) {
                materialsRoot = Path.of(s.trim()).toAbsolutePath().normalize();
            }
            Object dirId = opts.get(MemoryWorkspaceScope.OPTION_DGSPACE_AGENT_ID);
            if (dirId instanceof String s && !s.isBlank()) {
                agentDirId = s.trim();
            }
        }

        if (materialsRoot == null) {
            if (agentDirId == null) {
                agentDirId = agent.getName();
            }
            Path agentDir = DgSpacePaths.agentDir(
                    DgSpacePaths.agentsRepo(AgentRTProp.INSTANCE), agentDirId);
            if (Files.isDirectory(agentDir)) {
                materialsRoot = agentDir;
            } else {
                String sessionDir = Instance.directory();
                if (sessionDir != null && !sessionDir.isBlank()) {
                    materialsRoot = Path.of(sessionDir.trim()).toAbsolutePath().normalize();
                } else {
                    materialsRoot = agentDir;
                }
            }
        } else if (agentDirId == null) {
            agentDirId = materialsRoot.getFileName().toString();
        }

        return Optional.of(new WorkspaceRef(
                WorkspaceRef.SpaceType.AGENT,
                agent.getName(),
                materialsRoot,
                agentDirId,
                null,
                null));
    }

    private static Optional<WorkspaceRef> resolveAvatarWorkspace(AgentInfo agent, String userId) {
        AvatarInfo avatar = AvatarInfo.fromAgentInfo(agent);
        if (avatar == null) {
            return Optional.empty();
        }
        if (userId == null || userId.isBlank()) {
            return Optional.empty();
        }
        String owner = avatar.getUserId();
        if (owner != null && !owner.isBlank() && !owner.equals(userId)) {
            return Optional.empty();
        }

        String instanceId = avatar.getInstanceId();
        if (instanceId == null) {
            instanceId = agent.getName();
        }
        String avatarDir = avatar.getAvatarDir();

        Path materialsRoot = null;
        String workspaceRoot = avatar.getWorkspaceRoot();
        if (workspaceRoot != null && !workspaceRoot.isBlank()) {
            materialsRoot = Path.of(workspaceRoot.trim()).toAbsolutePath().normalize();
            if (avatarDir == null) {
                avatarDir = materialsRoot.getFileName().toString();
            }
        }

        if (materialsRoot == null) {
            if (avatarDir == null || avatarDir.isBlank()) {
                return Optional.empty();
            }
            materialsRoot = DgSpacePaths.avatarDir(
                    DgSpacePaths.doppelUserRepo(AgentRTProp.INSTANCE, userId), avatarDir);
        }

        return Optional.of(new WorkspaceRef(
                WorkspaceRef.SpaceType.AVATAR,
                instanceId,
                materialsRoot.toAbsolutePath().normalize(),
                null,
                avatarDir,
                userId));
    }

    private static void addSystemBundleRefIfPresent(AgentRTProp props, List<BundleRef> roots) {
        Path systemRoot = DgSpacePaths.systemRepo(props);
        if (Files.isDirectory(systemRoot)) {
            roots.add(new BundleRef(systemRoot, SystemAssets.PRIORITY, SystemAssets.BUNDLE_ID));
        }
    }
}
