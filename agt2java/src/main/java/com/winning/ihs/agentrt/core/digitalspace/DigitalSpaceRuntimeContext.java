package com.winning.ihs.agentrt.core.digitalspace;

import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.avatar.AvatarHelper;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.memory.MemoryWorkspaceScope;
import com.winning.ihs.agentrt.core.project.Instance;
import com.winning.ihs.agentrt.core.resource.ResourceRoot;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 运行时解析 agent/avatar → 数字空间 materialsRoot 与资源扫描根。 */
public final class DigitalSpaceRuntimeContext {

    public static final int PRIORITY_SYSTEM = 0;
    public static final int PRIORITY_DOPPEL = 1;

    private DigitalSpaceRuntimeContext() {}

    /**
     * 当前会话资源根（system 必选 + 可选 agent / doppel user / doppel avatar）。
     *
     * @param agentId  应用智能体目录名，可 null
     * @param userCode 裸 userCode，可 null
     * @param avatarId 分身目录名，可 null
     */
    public static List<ResourceRoot> resolveResourceRoots(String agentId, String userCode, String avatarId) {
        AgentRTProp props = AgentRTProp.INSTANCE;
        List<ResourceRoot> roots = new ArrayList<>();
        addSystemRoot(props, roots);
        if (agentId != null && !agentId.isBlank()) {
            Path dotAgent = DigitalSpacePathResolver.agentDotAgentDir(props, agentId.trim());
            if (Files.isDirectory(dotAgent)) {
                roots.add(new ResourceRoot(dotAgent, PRIORITY_SYSTEM, "agent-" + agentId.trim()));
            }
        }
        if (userCode != null && !userCode.isBlank()) {
            String code = userCode.trim();
            Path userRepo = DigitalSpacePathResolver.doppelUserRepo(props, code);
            Path userResource = DigitalSpacePathResolver.resolveResourceRoot(userRepo);
            if (Files.isDirectory(userResource)) {
                roots.add(new ResourceRoot(userResource, PRIORITY_DOPPEL, "doppel-user-" + code));
            }
            if (avatarId != null && !avatarId.isBlank()) {
                Path avatarAgent = DigitalSpacePathResolver.avatarDotAgentDir(userRepo, avatarId.trim());
                if (Files.isDirectory(avatarAgent)) {
                    roots.add(new ResourceRoot(avatarAgent, PRIORITY_DOPPEL, "doppel-avatar-" + avatarId.trim()));
                }
            }
        }
        return List.copyOf(roots);
    }

    /** 冷启动全量枚举：system + 全部 agents/.agent + 全部 doppel 用户/分身。 */
    public static List<ResourceRoot> resolveAllResourceRoots() throws IOException {
        AgentRTProp props = AgentRTProp.INSTANCE;
        List<ResourceRoot> roots = new ArrayList<>();
        addSystemRoot(props, roots);
        appendAllAgentRoots(props, roots);
        appendAllDoppelRoots(props, roots);
        return List.copyOf(roots);
    }

    /** 单用户 doppel 增量扫描根（system + 该用户 resource + 其下全部分身 .agent）。 */
    public static List<ResourceRoot> resolveDoppelUserResourceRoots(String userId) throws IOException {
        AgentRTProp props = AgentRTProp.INSTANCE;
        List<ResourceRoot> roots = new ArrayList<>();
        addSystemRoot(props, roots);
        String userCode = DigitalSpaceUserResolver.resolveUserCode(userId);
        Path userRepo = DigitalSpacePathResolver.doppelUserRepo(props, userCode);
        if (!Files.isDirectory(userRepo)) {
            return List.copyOf(roots);
        }
        Path userResource = DigitalSpacePathResolver.resolveResourceRoot(userRepo);
        if (Files.isDirectory(userResource)) {
            roots.add(new ResourceRoot(userResource, PRIORITY_DOPPEL, "doppel-user-" + userCode));
        }
        try (var stream = Files.list(userRepo)) {
            for (Path dir : stream.filter(Files::isDirectory).sorted().toList()) {
                String dirName = dir.getFileName().toString();
                if (DigitalSpacePathResolver.isHiddenOrResourceDir(dirName)) {
                    continue;
                }
                Path avatarAgent = dir.resolve(DigitalSpacePathResolver.AGENT_CONFIG_DIR);
                if (Files.isDirectory(avatarAgent)) {
                    roots.add(new ResourceRoot(avatarAgent, PRIORITY_DOPPEL, "doppel-avatar-" + dirName));
                }
            }
        }
        return List.copyOf(roots);
    }

    private static void addSystemRoot(AgentRTProp props, List<ResourceRoot> roots) {
        Path system = DigitalSpacePathResolver.systemRepo(props);
        if (Files.isDirectory(system)) {
            roots.add(new ResourceRoot(system, PRIORITY_SYSTEM, "system"));
        }
    }

    private static void appendAllAgentRoots(AgentRTProp props, List<ResourceRoot> roots) throws IOException {
        Path agentsRoot = DigitalSpacePathResolver.agentsRepo(props);
        if (!Files.isDirectory(agentsRoot)) {
            return;
        }
        try (var stream = Files.list(agentsRoot)) {
            for (Path agentDir : stream.filter(Files::isDirectory).sorted().toList()) {
                String agentId = agentDir.getFileName().toString();
                if (agentId.startsWith(".")) {
                    continue;
                }
                Path dotAgent = agentDir.resolve(DigitalSpacePathResolver.AGENT_CONFIG_DIR);
                if (Files.isDirectory(dotAgent)) {
                    roots.add(new ResourceRoot(dotAgent, PRIORITY_SYSTEM, "agent-" + agentId));
                }
            }
        }
    }

    private static void appendAllDoppelRoots(AgentRTProp props, List<ResourceRoot> roots) throws IOException {
        Path doppelRoot = DigitalSpacePathResolver.doppelRoot(props);
        if (!Files.isDirectory(doppelRoot)) {
            return;
        }
        try (var stream = Files.list(doppelRoot)) {
            for (Path userDir : stream.filter(Files::isDirectory).sorted().toList()) {
                String dirName = userDir.getFileName().toString();
                if (dirName.startsWith(".")) {
                    continue;
                }
                String userCode = DigitalSpaceUserResolver.userCodeFromRepoDirName(dirName);
                Path userResource = DigitalSpacePathResolver.resolveResourceRoot(userDir);
                if (Files.isDirectory(userResource)) {
                    roots.add(new ResourceRoot(userResource, PRIORITY_DOPPEL, "doppel-user-" + userCode));
                }
                try (var avatarStream = Files.list(userDir)) {
                    for (Path avatarDir : avatarStream.filter(Files::isDirectory).sorted().toList()) {
                        String avatarId = avatarDir.getFileName().toString();
                        if (DigitalSpacePathResolver.isHiddenOrResourceDir(avatarId)) {
                            continue;
                        }
                        Path avatarAgent = avatarDir.resolve(DigitalSpacePathResolver.AGENT_CONFIG_DIR);
                        if (Files.isDirectory(avatarAgent)) {
                            roots.add(new ResourceRoot(avatarAgent, PRIORITY_DOPPEL, "doppel-avatar-" + avatarId));
                        }
                    }
                }
            }
        }
    }

    public static Optional<DigitalSpaceSpaceRef> resolve(AgentInfo agent, String userId) {
        if (agent == null || !AgentRTProp.INSTANCE.getDigitalSpace().isConfigured()) {
            return Optional.empty();
        }
        if (AvatarHelper.isAvatar(agent)) {
            return resolveAvatar(agent, userId);
        }
        return resolveAgent(agent);
    }

    private static Optional<DigitalSpaceSpaceRef> resolveAgent(AgentInfo agent) {
        Map<String, Object> opts = agent.getOptions();
        String agentDirId = null;
        Path materialsRoot = null;

        if (opts != null) {
            Object rootVal = opts.get("workspace_root");
            if (rootVal instanceof String s && !s.isBlank()) {
                materialsRoot = Path.of(s.trim()).toAbsolutePath().normalize();
            }
            Object dirId = opts.get(MemoryWorkspaceScope.OPTION_DIGITAL_SPACE_AGENT_ID);
            if (dirId instanceof String s && !s.isBlank()) {
                agentDirId = s.trim();
            }
        }

        if (materialsRoot == null) {
            if (agentDirId == null) {
                agentDirId = agent.getName();
            }
            Path agentDir = DigitalSpacePathResolver.agentDir(
                    DigitalSpacePathResolver.agentsRepo(AgentRTProp.INSTANCE), agentDirId);
            if (Files.isDirectory(agentDir)) {
                materialsRoot = agentDir;
            } else {
                // 原生 agent（如 build）无 agents/{id}/ 目录时，与会话 cwd 对齐，避免 write 与 <env> cwd 不一致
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

        return Optional.of(new DigitalSpaceSpaceRef(
                DigitalSpaceSpaceRef.SpaceType.AGENT,
                agent.getName(),
                materialsRoot,
                agentDirId,
                null,
                null));
    }

    @SuppressWarnings("unchecked")
    private static Optional<DigitalSpaceSpaceRef> resolveAvatar(AgentInfo agent, String userId) {
        Map<String, Object> meta = AvatarHelper.avatarMeta(agent);
        if (meta == null) {
            return Optional.empty();
        }
        Object metaUserId = meta.get("userId");
        if (userId == null || userId.isBlank()) {
            return Optional.empty();
        }
        if (metaUserId instanceof String owner && !owner.isBlank() && !owner.equals(userId)) {
            return Optional.empty();
        }

        String instanceId = stringVal(meta.get("instanceId"));
        if (instanceId == null) {
            instanceId = agent.getName();
        }
        String avatarDir = stringVal(meta.get("avatarDir"));

        Path materialsRoot = null;
        Object rootVal = meta.get("workspace_root");
        if (rootVal instanceof String s && !s.isBlank()) {
            materialsRoot = Path.of(s.trim()).toAbsolutePath().normalize();
            if (avatarDir == null) {
                avatarDir = materialsRoot.getFileName().toString();
            }
        }

        if (materialsRoot == null) {
            if (avatarDir == null || avatarDir.isBlank()) {
                return Optional.empty();
            }
            materialsRoot = DigitalSpacePathResolver.avatarDir(
                    DigitalSpacePathResolver.doppelUserRepo(AgentRTProp.INSTANCE, userId), avatarDir);
        }

        return Optional.of(new DigitalSpaceSpaceRef(
                DigitalSpaceSpaceRef.SpaceType.AVATAR,
                instanceId,
                materialsRoot.toAbsolutePath().normalize(),
                null,
                avatarDir,
                userId));
    }

    private static String stringVal(Object value) {
        if (value instanceof String s && !s.isBlank()) {
            return s.trim();
        }
        return null;
    }
}
