package com.winning.ihs.agentrt.core.dgspace;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.avatar.AvatarHelper;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.memory.MemoryWorkspaceScope;
import com.winning.ihs.agentrt.core.project.Instance;
import com.winning.ihs.agentrt.core.bundle.BundleRef;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 运行时解析 agent/avatar → 数字空间 materialsRoot 与资源扫描根 */
public final class DgSpaceRuntimeContext {

    public static final int PRIORITY_SYSTEM = 0;
    public static final int PRIORITY_DOPPEL = 1;

    private DgSpaceRuntimeContext() {}

    /**
        * 当前会话资源根（system 必选 + 可选 agent / doppel user / doppel avatar）
        * @param agentId  应用智能体目录名，可 null
        * @param userCode 裸 userCode，可 null
        * @param avatarId 分身目录名，可 null
     */
    public static List<BundleRef> resolveBundleRefs(String agentId, String userCode, String avatarId) {
        AgentRTProp props = AgentRTProp.INSTANCE;
        List<BundleRef> roots = new ArrayList<>();
        addSystemRoot(props, roots);
        if (agentId != null && !agentId.isBlank()) {
            Path dotAgent = DgSpacePathResolver.agentDotAgentDir(props, agentId.trim());
            if (Files.isDirectory(dotAgent)) {
                roots.add(new BundleRef(dotAgent, PRIORITY_SYSTEM, "agent-" + agentId.trim()));
            }
        }
        if (userCode != null && !userCode.isBlank()) {
            String code = userCode.trim();
            Path userRepo = DgSpacePathResolver.doppelUserRepo(props, code);
            Path userShared = DgSpacePathResolver.userSharedDir(userRepo);
            if (Files.isDirectory(userShared)) {
                roots.add(new BundleRef(userShared, PRIORITY_DOPPEL, "doppel-shared-" + code));
            }
            if (avatarId != null && !avatarId.isBlank()) {
                Path avatarAgent = DgSpacePathResolver.avatarDotAgentDir(userRepo, avatarId.trim());
                if (Files.isDirectory(avatarAgent)) {
                    roots.add(new BundleRef(avatarAgent, PRIORITY_DOPPEL, "doppel-avatar-" + avatarId.trim()));
                }
            }
        }
        return List.copyOf(roots);
    }

    /**
        * 按当前请求上下文解析资源扫描根：system（必选）+ 当前 agent + 当前 doppel 用户/分身
        * 无 RequestCtx 或未绑定数字空间时，仅返回 system 根
     */
    public static List<BundleRef> resolveBundleRefsForRequest() {
        DgSpaceSpaceRef ref = RequestCtx.currentDgSpaceRef();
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
                userCode = DgSpaceUserResolver.resolveUserCode(ref.ownerUserId());
            }
        }
        if (userCode == null || userCode.isBlank()) {
            String userId = RequestCtx.currentUserId();
            if (userId != null && !userId.isBlank()) {
                userCode = DgSpaceUserResolver.resolveUserCode(userId);
            }
        }
        return resolveBundleRefs(agentId, userCode, avatarId);
    }

    /**
     * 解析资源扫描根：RequestCtx 中的 agent/avatar + 当前 {@link AgentInfo} 上的 dgspace_agent_id（兜底）。
     * 避免仅 system scope 时漏扫 {@code agents/{id}/.agent/mcp/mcp.yaml}。
     */
    public static List<BundleRef> resolveBundleRefsForAgent(com.winning.ihs.agentrt.core.agents.AgentInfo agent) {
        List<BundleRef> roots = new ArrayList<>(resolveBundleRefsForRequest());
        if (agent == null) {
            return List.copyOf(roots);
        }
        String agentDirId = com.winning.ihs.agentrt.core.memory.MemoryWorkspaceScope.dgSpaceAgentId(agent);
        if (agentDirId == null || agentDirId.isBlank()) {
            agentDirId = agent.getName();
        }
        if (agentDirId == null || agentDirId.isBlank()) {
            return List.copyOf(roots);
        }
        String bundleId = "agent-" + agentDirId.trim();
        boolean already = roots.stream().anyMatch(r -> bundleId.equals(r.bundleId()));
        if (already) {
            return List.copyOf(roots);
        }
        Path dotAgent = DgSpacePathResolver.agentDotAgentDir(AgentRTProp.INSTANCE, agentDirId.trim());
        if (Files.isDirectory(dotAgent)) {
            roots.add(new BundleRef(dotAgent, PRIORITY_SYSTEM, bundleId));
        } else {
            org.slf4j.LoggerFactory.getLogger(DgSpaceRuntimeContext.class)
                    .warn("Agent dgspace .agent dir missing for {}: {}", agentDirId, dotAgent);
        }
        return List.copyOf(roots);
    }

    /** 冷启动全量枚举：system + 全部 agents/.agent + 全部 doppel 用户/分身 */
    public static List<BundleRef> resolveAllBundleRefs() throws IOException {
        AgentRTProp props = AgentRTProp.INSTANCE;
        List<BundleRef> roots = new ArrayList<>();
        addSystemRoot(props, roots);
        appendAllAgentRoots(props, roots);
        appendAllDoppelRoots(props, roots);
        return List.copyOf(roots);
    }

    /** 单用户 doppel 增量扫描根（system + 该用户 shared + 其下全部分身 .agent） */
    public static List<BundleRef> resolveDoppelUserBundleRefs(String userId) throws IOException {
        AgentRTProp props = AgentRTProp.INSTANCE;
        List<BundleRef> roots = new ArrayList<>();
        addSystemRoot(props, roots);
        String userCode = DgSpaceUserResolver.resolveUserCode(userId);
        Path userRepo = DgSpacePathResolver.doppelUserRepo(props, userCode);
        if (!Files.isDirectory(userRepo)) {
            return List.copyOf(roots);
        }
        Path userShared = DgSpacePathResolver.userSharedDir(userRepo);
        if (Files.isDirectory(userShared)) {
            roots.add(new BundleRef(userShared, PRIORITY_DOPPEL, "doppel-shared-" + userCode));
        }
        try (var stream = Files.list(userRepo)) {
            for (Path dir : stream.filter(Files::isDirectory).sorted().toList()) {
                String dirName = dir.getFileName().toString();
                if (DgSpacePathResolver.isHiddenOrSharedDir(dirName)) {
                    continue;
                }
                Path avatarAgent = dir.resolve(DgSpacePathResolver.AGENT_CONFIG_DIR);
                if (Files.isDirectory(avatarAgent)) {
                    roots.add(new BundleRef(avatarAgent, PRIORITY_DOPPEL, "doppel-avatar-" + dirName));
                }
            }
        }
        return List.copyOf(roots);
    }

    private static void addSystemRoot(AgentRTProp props, List<BundleRef> roots) {
        Path system = DgSpacePathResolver.systemRepo(props);
        if (Files.isDirectory(system)) {
            roots.add(new BundleRef(system, PRIORITY_SYSTEM, "system"));
        }
    }

    private static void appendAllAgentRoots(AgentRTProp props, List<BundleRef> roots) throws IOException {
        Path agentsRoot = DgSpacePathResolver.agentsRepo(props);
        if (!Files.isDirectory(agentsRoot)) {
            return;
        }
        try (var stream = Files.list(agentsRoot)) {
            for (Path agentDir : stream.filter(Files::isDirectory).sorted().toList()) {
                String agentId = agentDir.getFileName().toString();
                if (agentId.startsWith(".")) {
                    continue;
                }
                Path dotAgent = agentDir.resolve(DgSpacePathResolver.AGENT_CONFIG_DIR);
                if (Files.isDirectory(dotAgent)) {
                    roots.add(new BundleRef(dotAgent, PRIORITY_SYSTEM, "agent-" + agentId));
                }
            }
        }
    }

    private static void appendAllDoppelRoots(AgentRTProp props, List<BundleRef> roots) throws IOException {
        Path doppelRoot = DgSpacePathResolver.doppelRoot(props);
        if (!Files.isDirectory(doppelRoot)) {
            return;
        }
        try (var stream = Files.list(doppelRoot)) {
            for (Path userDir : stream.filter(Files::isDirectory).sorted().toList()) {
                String dirName = userDir.getFileName().toString();
                if (dirName.startsWith(".")) {
                    continue;
                }
                String userCode = DgSpaceUserResolver.userCodeFromRepoDirName(dirName);
                Path userShared = DgSpacePathResolver.userSharedDir(userDir);
                if (Files.isDirectory(userShared)) {
                    roots.add(new BundleRef(userShared, PRIORITY_DOPPEL, "doppel-shared-" + userCode));
                }
                try (var avatarStream = Files.list(userDir)) {
                    for (Path avatarDir : avatarStream.filter(Files::isDirectory).sorted().toList()) {
                        String avatarId = avatarDir.getFileName().toString();
                        if (DgSpacePathResolver.isHiddenOrSharedDir(avatarId)) {
                            continue;
                        }
                        Path avatarAgent = avatarDir.resolve(DgSpacePathResolver.AGENT_CONFIG_DIR);
                        if (Files.isDirectory(avatarAgent)) {
                            roots.add(new BundleRef(avatarAgent, PRIORITY_DOPPEL, "doppel-avatar-" + avatarId));
                        }
                    }
                }
            }
        }
    }

    public static Optional<DgSpaceSpaceRef> resolve(AgentInfo agent, String userId) {
        if (agent == null || !AgentRTProp.INSTANCE.getDgSpace().isConfigured()) {
            return Optional.empty();
        }
        if (AvatarHelper.isAvatar(agent)) {
            return resolveAvatar(agent, userId);
        }
        return resolveAgent(agent);
    }

    private static Optional<DgSpaceSpaceRef> resolveAgent(AgentInfo agent) {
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
            Path agentDir = DgSpacePathResolver.agentDir(
                    DgSpacePathResolver.agentsRepo(AgentRTProp.INSTANCE), agentDirId);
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

        return Optional.of(new DgSpaceSpaceRef(
                DgSpaceSpaceRef.SpaceType.AGENT,
                agent.getName(),
                materialsRoot,
                agentDirId,
                null,
                null));
    }

    @SuppressWarnings("unchecked")
    private static Optional<DgSpaceSpaceRef> resolveAvatar(AgentInfo agent, String userId) {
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
            materialsRoot = DgSpacePathResolver.avatarDir(
                    DgSpacePathResolver.doppelUserRepo(AgentRTProp.INSTANCE, userId), avatarDir);
        }

        return Optional.of(new DgSpaceSpaceRef(
                DgSpaceSpaceRef.SpaceType.AVATAR,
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
