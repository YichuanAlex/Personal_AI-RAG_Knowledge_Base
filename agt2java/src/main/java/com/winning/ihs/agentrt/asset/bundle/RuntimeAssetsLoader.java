package com.winning.ihs.agentrt.asset.bundle;

import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.avatar.AvatarInfo;
import com.winning.ihs.agentrt.asset.builtin.BuiltinSkillsBundleRef;
import com.winning.ihs.agentrt.asset.bundle.BundleRootResolver;
import com.winning.ihs.agentrt.asset.group.GroupSeatScope;
import com.winning.ihs.agentrt.asset.policy.BundleAssetsPolicy;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import com.winning.ihs.agentrt.core.mcpsdk.McpRuntimeRegistry;
import com.winning.ihs.agentrt.core.skills.SkillService;
import com.winning.ihs.agentrt.tools.base.ContextHolder;
import com.winning.ihs.agentrt.tools.db.DbHealthService;
import com.winning.ihs.agentrt.tools.db.SchemaIndex;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/** 运行时资源编排 — roots 解析、多 bundle 合并缓存、policy 裁剪。 */
public final class RuntimeAssetsLoader {

    private static final Logger log = LoggerFactory.getLogger(RuntimeAssetsLoader.class);

    private static final ConcurrentHashMap<String, BundleAssets> CACHE = new ConcurrentHashMap<>();

    private RuntimeAssetsLoader() {}

    public static String scopeKey(List<BundleRef> roots) {
        if (roots == null || roots.isEmpty()) {
            return "system";
        }
        return roots.stream().map(BundleRef::bundleId).collect(Collectors.joining("|"));
    }

    public static List<BundleRef> rootsForCurrentRequest() {
        List<BundleRef> roots = BundleRootResolver.resolveBundleRefsForRequest();
        return appendGroupBundleRefs(roots, ContextHolder.getAgentName());
    }

    public static List<BundleRef> rootsFor(AgentInfo agent) {
        if (agent == null) {
            return BundleRootResolver.resolveBundleRefs(null, null, null);
        }
        AvatarInfo avatar = AvatarInfo.fromAgentInfo(agent);
        if (avatar != null) {
            String userId = avatar.getUserId();
            List<BundleRef> roots = BundleRootResolver.resolveBundleRefsForAgentInfo(avatar, userId);
            return appendGroupBundleRefs(appendBuiltinSkillsIfFullAccess(roots, agent), agent.getName());
        }
        List<BundleRef> refs = BundleRootResolver.resolveBundleRefsForAgent(agent);
        return appendGroupBundleRefs(appendBuiltinSkillsIfFullAccess(refs, agent), agent.getName());
    }

    /** fullAccess 智能体（build）追加内置管理类技能 bundle（agent_create/avatar_create）。 */
    private static List<BundleRef> appendBuiltinSkillsIfFullAccess(List<BundleRef> roots, AgentInfo agent) {
        if (agent == null || !agent.isFullAccess()) {
            return roots;
        }
        var builtin = BuiltinSkillsBundleRef.get();
        if (builtin.isEmpty()) {
            return roots;
        }
        List<BundleRef> result = new ArrayList<>(roots);
        result.add(builtin.get());
        return result;
    }

    public static BundleAssets loadMerged(List<BundleRef> roots) {
        String key = scopeKey(roots);
        return CACHE.computeIfAbsent(key, k -> {
            BundleAssets merged = mergeRoots(k, roots);
            log.info("Merged assets loaded: scopeKey={}, skills={}, cliTools={}, mcps={}, a2ui={}, rest={}, jobs={}",
                    k,
                    merged.skills().size(),
                    merged.cliTools().size(),
                    merged.mcps().size(),
                    merged.a2ui().forms().size(),
                    merged.rest().size(),
                    merged.jobs().size());
            return merged;
        });
    }

    public static BundleAssets loadMergedForCurrentRequest() {
        return loadMerged(rootsForCurrentRequest());
    }

    public static BundleAssets loadMergedFor(AgentInfo agent) {
        return loadMerged(rootsFor(agent));
    }

    public static BundleAssets resolve(AgentInfo agent, List<BundleRef> roots) {
        BundleAssets raw = loadMerged(roots);
        BundleAssets filtered = BundleAssetsPolicy.apply(raw, agent);
        return BundleAssetsMerger.labeled(filtered, scopeKey(roots));
    }

    public static BundleAssets resolveFor(AgentInfo agent) {
        if (agent == null) {
            return BundleAssets.empty("empty");
        }
        return resolve(agent, rootsFor(agent));
    }

    public static Set<String> currentMcpServerNames() {
        return loadMergedForCurrentRequest().mcpServerNames();
    }

    /**
     * 会话内刷新当前 Scope 的 MCP（热加载 / 新增 bundle）。
     * 应用级 MCP 由 {@link McpClientService#initAll()} 连接；数字空间 MCP 按 scope 注册并连接。
     */
    public static void ensureScopeMcpsConnected() {
        if (McpClientService.INSTANCE == null) {
            return;
        }
        for (McpResource resource : loadMergedForCurrentRequest().mcps()) {
            McpRuntimeRegistry.applyScopedMcp(resource);
            McpRuntimeRegistry.ensureConnected(resource);
        }
    }

    /**
     * 按 effective agent 触发其 scope 内 MCP 的注册与连接 — 供连接器列表等入口调用，
     * 避免必须先发消息才建连（指纹检查保证已连接的不会重连）。
     */
    public static void ensureScopeMcpsConnectedFor(AgentInfo agent) {
        if (McpClientService.INSTANCE == null || agent == null) {
            return;
        }
        for (McpResource resource : loadMergedFor(agent).mcps()) {
            McpRuntimeRegistry.applyScopedMcp(resource);
            McpRuntimeRegistry.ensureConnected(resource);
        }
    }

    public static void invalidateAll() {
        CACHE.clear();
        SchemaIndex.Cache.invalidateAll();
        DbHealthService.invalidateAll();
        if (SkillService.INSTANCE != null) {
            SkillService.INSTANCE.invalidateCache();
        }
    }

    public static void invalidateByBundleId(String bundleId) {
        if (bundleId == null || bundleId.isBlank()) {
            return;
        }
        CACHE.keySet().removeIf(key -> key.equals(bundleId) || key.contains(bundleId));
        SchemaIndex.Cache.invalidateAll();
        DbHealthService.invalidateAll();
        if (SkillService.INSTANCE != null) {
            SkillService.INSTANCE.invalidateCache();
        }
    }

    public static void invalidateForUserCode(String userCode) {
        if (userCode == null || userCode.isBlank()) {
            return;
        }
        String marker = "doppel-shared-" + userCode.trim();
        CACHE.keySet().removeIf(key -> key.contains(marker) || key.contains("doppel-avatar-"));
        if (SkillService.INSTANCE != null) {
            SkillService.INSTANCE.invalidateCache();
        }
    }

    static BundleAssets mergeRoots(String scopeKey, List<BundleRef> roots) {
        String key = scopeKey != null && !scopeKey.isBlank() ? scopeKey : "empty";
        if (roots == null || roots.isEmpty()) {
            return BundleAssets.empty(key);
        }
        List<BundleAssets> layers = new ArrayList<>(roots.size());
        for (BundleRef ref : roots) {
            if (ref == null || ref.path() == null) {
                continue;
            }
            layers.add(BundleService.load(ref));
        }
        return BundleAssetsMerger.labeled(BundleAssetsMerger.mergeAll(layers), key);
    }

    private static List<BundleRef> appendGroupBundleRefs(List<BundleRef> roots, String agentName) {
        String sessionId = RequestCtx.currentSessionId();
        String scopeAgentName = agentName != null && !agentName.isBlank()
                ? agentName.trim()
                : ContextHolder.getAgentName();
        return GroupSeatScope.appendGroupBundleRefs(roots, sessionId, scopeAgentName);
    }
}
