package com.winning.ihs.agentrt.asset.dgspace;

import com.winning.ihs.agentrt.asset.agent.Agent;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.agent.AgentRegistry;
import com.winning.ihs.agentrt.asset.agent.AgentService;
import com.winning.ihs.agentrt.asset.avatar.Avatar;
import com.winning.ihs.agentrt.asset.avatar.AvatarInfo;
import com.winning.ihs.agentrt.asset.avatar.AvatarRegistry;
import com.winning.ihs.agentrt.asset.avatar.AvatarService;
import com.winning.ihs.agentrt.asset.bundle.BundleRootResolver;
import com.winning.ihs.agentrt.asset.bundle.BundleService;
import com.winning.ihs.agentrt.asset.bundle.BundleAssets;
import com.winning.ihs.agentrt.asset.bundle.RuntimeAssetsLoader;
import com.winning.ihs.agentrt.asset.group.EffectiveAgentResolver;
import com.winning.ihs.agentrt.asset.group.GroupInfo;
import com.winning.ihs.agentrt.asset.group.GroupMaterialsBinder;
import com.winning.ihs.agentrt.asset.group.GroupMember;
import com.winning.ihs.agentrt.asset.group.GroupRegistry;
import com.winning.ihs.agentrt.asset.group.GroupSeat;
import com.winning.ihs.agentrt.asset.system.SystemAssets;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.DgSpaceConfig;
import com.winning.ihs.agentrt.core.project.InstanceContext;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * 数字空间唯一服务入口 — load/reload、Git 同步、四仓 catalog、有效资源、工作区绑定。
 */
@Service
public class DgspaceService {

    public static volatile DgspaceService INSTANCE;

    private static final Logger log = LoggerFactory.getLogger(DgspaceService.class);

    private final AgentRTProp props;

    public DgspaceService() {
        this(AgentRTProp.INSTANCE, true);
    }

    /** 测试或非 Spring 场景：不覆盖全局 INSTANCE。 */
    public static DgspaceService view(AgentRTProp props) {
        if (props == null) {
            return null;
        }
        return new DgspaceService(props, false);
    }

    /** 当前进程服务实例；未就绪时按配置构造临时视图。 */
    public static DgspaceService current() {
        if (!isEnabled()) {
            return null;
        }
        DgspaceService hit = INSTANCE;
        if (hit != null) {
            return hit;
        }
        return view(AgentRTProp.INSTANCE);
    }

    private DgspaceService(AgentRTProp props, boolean registerInstance) {
        this.props = Objects.requireNonNull(props, "props");
        if (registerInstance) {
            INSTANCE = this;
        }
    }

    @PostConstruct
    void onStartup() {
        load();
    }

    // ── 生命周期 ─────────────────────────────────────────────

    public static boolean isEnabled() {
        DgSpaceConfig cfg = AgentRTProp.INSTANCE.getDgSpace();
        if (cfg.isConfigured()) {
            return true;
        }
        String repoRoot = cfg.getRepoRoot();
        if (repoRoot == null || repoRoot.isBlank()) {
            return false;
        }
        return Files.isDirectory(DgSpacePaths.repoRoot(AgentRTProp.INSTANCE));
    }

    public void load() {
        if (!isEnabled()) {
            log.debug("Dgspace load skipped (not enabled)");
            return;
        }
        try {
            if (props.getDgSpace().isPlatformGitConfigured()) {
                ensurePlatformRepo();
            }
        } catch (Exception e) {
            log.warn("Dgspace platform ensure on startup failed: {}", e.getMessage());
        }
    }

    public void reload() {
        if (!isEnabled()) {
            log.debug("Dgspace reload skipped (not enabled)");
            return;
        }
        log.info("Dgspace hot reload started");
        invalidateAll();
        GroupRegistry.reload();
        reloadAgents();
        reloadAvatars();
        scanSummary();
        log.info("Dgspace hot reload completed");
    }

    public void invalidateAll() {
        if (BundleService.INSTANCE != null) {
            BundleService.INSTANCE.invalidateAll();
        }
        RuntimeAssetsLoader.invalidateAll();
    }

    public void invalidateUser(String userId) {
        if (userId == null || userId.isBlank()) {
            return;
        }
        String userCode = UserCodeResolver.resolveUserCode(userId);
        RuntimeAssetsLoader.invalidateForUserCode(userCode);
    }

    // ── Git 同步 ───────────────────────────────────────────

    public boolean isGitSyncEnabled() {
        return DgSpaceGitSync.isGitSyncEnabled(props);
    }

    public Path ensurePlatformRepo() throws Exception {
        return DgSpaceGitSync.ensure(props, GitRepoKind.PLATFORM, null);
    }

    public boolean pullPlatform() throws Exception {
        return DgSpaceGitSync.pull(props, GitRepoKind.PLATFORM, null);
    }

    public Path ensureUserRepo(String userId) throws Exception {
        return DgSpaceGitSync.ensure(props, GitRepoKind.DOPPEL_USER, userId);
    }

    public boolean pullUser(String userId) throws Exception {
        return DgSpaceGitSync.pull(props, GitRepoKind.DOPPEL_USER, userId);
    }

    /** 拉取所有已 cache / 磁盘上的 doppel 用户仓；任一变更返回 true。 */
    public boolean pullActiveUsers() {
        if (!props.getDgSpace().getDoppel().isConfigured()) {
            return false;
        }
        boolean changed = false;
        for (String userId : listActiveDoppelUserIds()) {
            try {
                if (pullUser(userId)) {
                    changed = true;
                    log.info("Digital space user repo updated for user {}", userId);
                }
            } catch (Exception e) {
                log.warn("Pull digital space user repo failed for {}: {}", userId, e.getMessage());
            }
        }
        return changed;
    }

    public boolean pullContent(ContentKind kind, String userId) throws Exception {
        return DgSpaceGitSync.pullContent(props, kind, userId);
    }

    public String doppelRemoteUrl(String userId) {
        return DgSpaceGitSync.remoteUrl(props, GitRepoKind.DOPPEL_USER, userId);
    }

    public static boolean isGitRepo(Path localPath) {
        return DgSpaceGitSync.isGitRepo(localPath);
    }

    // ── 路径 ───────────────────────────────────────────────

    public AgentRTProp props() {
        return props;
    }

    public Path repoRoot() {
        return DgSpacePaths.repoRoot(props);
    }

    public Path contentRoot(ContentKind kind) {
        return contentRoot(kind, null);
    }

    public Path contentRoot(ContentKind kind, String userId) {
        return DgSpacePaths.contentRoot(props, kind, userId);
    }

    public List<Path> fsBrowseRoots(String userId) {
        return DgSpacePaths.fsBrowseReadRoots(props, userId);
    }

    // ── Catalog ────────────────────────────────────────────

    public BundleAssets system() {
        BundleAssets loaded = SystemAssets.load(props);
        return loaded != null ? loaded : BundleAssets.empty(SystemAssets.BUNDLE_ID);
    }

    public Map<String, AgentInfo> listAgents() {
        return AgentRegistry.list();
    }

    public AgentInfo getAgent(String name) {
        return AgentRegistry.get(name);
    }

    public Agent resolveAgent(String name) {
        return Agent.resolve(name);
    }

    public List<AvatarInfo> listAvatars(String userId) {
        return AvatarRegistry.list(userId);
    }

    public AvatarInfo getAvatar(String userId, String instanceId) {
        return Avatar.get(userId, instanceId);
    }

    public Avatar resolveAvatar(String userId, String instanceId) {
        return Avatar.resolve(userId, instanceId);
    }

    public List<GroupInfo> listGroups() {
        return GroupRegistry.list();
    }

    public GroupInfo getGroup(String groupId) {
        return GroupRegistry.get(groupId);
    }

    public GroupMember getGroupSeat(String groupId, String seatId) {
        return GroupSeat.get(groupId, seatId);
    }

    public GroupSeat resolveGroupSeat(String groupId, String seatId) {
        return GroupSeat.resolve(groupId, seatId);
    }

    public List<String> listAgentDirIds() {
        return DgSpacePaths.listChildDirNames(contentRoot(ContentKind.AGENTS), true);
    }

    public List<String> listGroupDirIds() {
        return DgSpacePaths.listChildDirNames(contentRoot(ContentKind.GROUP), true);
    }

    public List<String> listDoppelUserIds() {
        return DgSpacePaths.listChildDirNames(contentRoot(ContentKind.DOPPEL), true);
    }

    // ── 有效资源 ───────────────────────────────────────────

    public BundleAssets assetsFor(AgentInfo agent) {
        return RuntimeAssetsLoader.resolveFor(agent);
    }

    public BundleAssets assetsForCurrentRequest() {
        return RuntimeAssetsLoader.loadMergedForCurrentRequest();
    }

    public void ensureScopeMcpsConnected() {
        RuntimeAssetsLoader.ensureScopeMcpsConnected();
    }

    // ── 工作区 ─────────────────────────────────────────────

    public Optional<WorkspaceRef> resolveWorkspace(AgentInfo agent, String userId) {
        return BundleRootResolver.resolveWorkspace(agent, userId);
    }

    public void bindWorkspace(AgentInfo agent) {
        String sessionId = RequestCtx.currentSessionId();
        var groupRef = GroupMaterialsBinder.coordinatorSpaceRef(sessionId, agent);
        if (groupRef.isPresent()) {
            WorkspaceRef ref = groupRef.get();
            RequestCtx.setDgSpaceRef(ref);
            InstanceContext.set(ref.materialsRoot().toString());
            return;
        }
        BundleRootResolver.resolveWorkspace(agent, RequestCtx.currentUserId())
                .ifPresentOrElse(ref -> {
                    RequestCtx.setDgSpaceRef(ref);
                    InstanceContext.set(ref.materialsRoot().toString());
                }, () -> {
                    RequestCtx.setDgSpaceRef(null);
                    restoreSessionDirectory();
                });
    }

    public void bindWorkspace(String sessionId, String agentName) {
        if (agentName == null || agentName.isBlank()) {
            RequestCtx.setDgSpaceRef(null);
            restoreSessionDirectory();
            return;
        }
        Agent runtime = EffectiveAgentResolver.resolveRuntime(agentName);
        AgentInfo base = runtime != null ? runtime.info() : null;
        AgentInfo agent = EffectiveAgentResolver.resolveEffectiveAgent(sessionId, agentName, base);
        if (agent == null) {
            agent = base;
        }
        if (agent == null) {
            RequestCtx.setDgSpaceRef(null);
            restoreSessionDirectory();
            return;
        }
        bindWorkspace(agent);
    }

    public void bindWorkspace(String agentName) {
        bindWorkspace(RequestCtx.currentSessionId(), agentName);
    }

    /** 静态便捷入口 — 替代已删除的 AssetRuntimeBinder。 */
    public static void bindForAgent(AgentInfo agent) {
        DgspaceService svc = current();
        if (svc != null) {
            svc.bindWorkspace(agent);
        }
    }

    public static void bindForAgentName(String sessionId, String agentName) {
        DgspaceService svc = current();
        if (svc != null) {
            svc.bindWorkspace(sessionId, agentName);
        }
    }

    public static void bindForAgentName(String agentName) {
        bindForAgentName(RequestCtx.currentSessionId(), agentName);
    }

    // ── 管理 ───────────────────────────────────────────────

    public ScanSummary scanSummary() {
        Path root = repoRoot();
        boolean repoPresent = root != null && Files.isDirectory(root);
        int agentDirs = listAgentDirIds().size();
        int agentRegistered = listAgents().size();
        int groupDirs = listGroupDirIds().size();
        int groupRegistered = listGroups().size();
        int doppelUsers = listDoppelUserIds().size();

        BundleAssets systemBundle = system();
        return new ScanSummary(
                repoPresent,
                agentDirs,
                agentRegistered,
                groupDirs,
                groupRegistered,
                doppelUsers,
                systemBundle.skills().size(),
                systemBundle.cliTools().size(),
                systemBundle.mcps().size(),
                systemBundle.a2ui().forms().size(),
                systemBundle.rest().size(),
                systemBundle.jobs().size());
    }

    public record ScanSummary(boolean repoPresent,
                              int agentDirCount,
                              int agentRegisteredCount,
                              int groupDirCount,
                              int groupRegisteredCount,
                              int doppelUserCount,
                              int systemSkills,
                              int systemCliTools,
                              int systemMcps,
                              int systemA2ui,
                              int systemRest,
                              int systemJobs) {}

    private List<String> listActiveDoppelUserIds() {
        Set<String> userIds = new LinkedHashSet<>();
        userIds.addAll(listDoppelUserIds());
        userIds.addAll(AvatarRegistry.snapshotCachedUserIds());
        Path doppelRoot = contentRoot(ContentKind.DOPPEL);
        if (Files.isDirectory(doppelRoot)) {
            try (var stream = Files.list(doppelRoot)) {
                stream.filter(Files::isDirectory)
                        .filter(DgSpaceGitSync::isGitRepo)
                        .map(UserCodeResolver::resolveUserIdFromRepoDir)
                        .filter(id -> id != null && !id.isBlank())
                        .forEach(userIds::add);
            } catch (Exception e) {
                log.warn("Failed to list git doppel users: {}", e.getMessage());
            }
        }
        return List.copyOf(userIds);
    }

    private void reloadAgents() {
        AgentService service = AgentService.INSTANCE;
        if (service == null) {
            return;
        }
        service.invalidateAgentRegistry();
        service.listAgents();
    }

    private void reloadAvatars() {
        if (!AvatarService.isEnabled()) {
            return;
        }
        Set<String> userIds = new LinkedHashSet<>(listDoppelUserIds());
        userIds.addAll(AvatarRegistry.snapshotCachedUserIds());
        AvatarRegistry.clear();
        for (String userId : userIds) {
            try {
                AvatarService.ensureUserLoaded(userId);
            } catch (Exception e) {
                log.warn("Avatar reload failed for user {}: {}", userId, e.getMessage());
            }
        }
    }

    private static void restoreSessionDirectory() {
        String sessionDir = RequestCtx.sessionDirectory();
        if (sessionDir != null && !sessionDir.isBlank()) {
            InstanceContext.set(sessionDir);
        }
    }
}
