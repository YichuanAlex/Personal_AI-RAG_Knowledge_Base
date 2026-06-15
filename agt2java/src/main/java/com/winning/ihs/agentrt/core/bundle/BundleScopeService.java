package com.winning.ihs.agentrt.core.bundle;

import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.dgspace.DgSpaceRuntimeContext;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import com.winning.ihs.agentrt.core.mcpsdk.McpRuntimeRegistry;
import com.winning.ihs.agentrt.core.skills.SkillService;
import com.winning.ihs.agentrt.tools.db.DbHealthService;
import com.winning.ihs.agentrt.tools.db.SchemaIndex;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * 数字空间 v3 — 按会话 Scope 加载并缓存 ScopedBundle。
 */
@Service
public class BundleScopeService {

    public static volatile BundleScopeService INSTANCE;

    private static final Logger log = LoggerFactory.getLogger(BundleScopeService.class);

    private final ConcurrentHashMap<String, ScopedBundle> cache = new ConcurrentHashMap<>();

    public BundleScopeService() {
        INSTANCE = this;
    }

    public static String scopeKey(List<BundleRef> roots) {
        if (roots == null || roots.isEmpty()) {
            return "system";
        }
        return roots.stream().map(BundleRef::bundleId).collect(Collectors.joining("|"));
    }

    public ScopedBundle getCurrentBundle() {
        List<BundleRef> roots = DgSpaceRuntimeContext.resolveBundleRefsForRequest();
        return getBundle(roots);
    }

    public ScopedBundle getBundleForAgent(AgentInfo agent) {
        List<BundleRef> refs = DgSpaceRuntimeContext.resolveBundleRefsForAgent(agent);
        return getBundle(refs);
    }

    public ScopedBundle getBundle(List<BundleRef> roots) {
        String key = scopeKey(roots);
        return cache.computeIfAbsent(key, k -> {
            ScopedBundle bundle = BundleScopeScanner.scan(k, roots);
            log.info("Scoped resource bundle loaded: scopeKey={}, skills={}, cliTools={}, mcps={}, a2uiDirs={}",
                    k,
                    bundle.skillEntries().size(),
                    bundle.cliTools().size(),
                    bundle.mcps().size(),
                    bundle.a2uiDirs().size());
            return bundle;
        });
    }

    public Set<String> getCurrentMcpServerNames() {
        return getCurrentBundle().mcpServerNames();
    }

    /**
     * 会话内刷新当前 Scope 的 MCP（热加载 / 启动后新增的 bundle）。
     * 启动阶段已由 {@link McpDgSpaceBootstrap} + {@link com.winning.ihs.agentrt.core.mcpsdk.McpClientService#initAll()} 完成注册与连接。
     */
    public void ensureScopeMcpsConnected() {
        if (McpClientService.INSTANCE == null) {
            return;
        }
        ScopedBundle bundle = getCurrentBundle();
        for (BundleMcpLoader.McpResource resource : bundle.mcps()) {
            McpRuntimeRegistry.applyScopedMcp(resource);
            McpRuntimeRegistry.ensureConnected(resource);
        }
    }

    public void invalidateAll() {
        cache.clear();
        SchemaIndex.Cache.invalidateAll();
        DbHealthService.invalidateAll();
        if (SkillService.INSTANCE != null) {
            SkillService.INSTANCE.invalidateCache();
        }
    }

    public void invalidateByBundleId(String bundleId) {
        if (bundleId == null || bundleId.isBlank()) {
            return;
        }
        cache.keySet().removeIf(key -> key.equals(bundleId) || key.contains(bundleId));
        SchemaIndex.Cache.invalidateAll();
        DbHealthService.invalidateAll();
        if (SkillService.INSTANCE != null) {
            SkillService.INSTANCE.invalidateCache();
        }
    }

    public void invalidateForUserCode(String userCode) {
        if (userCode == null || userCode.isBlank()) {
            return;
        }
        String marker = "doppel-shared-" + userCode.trim();
        cache.keySet().removeIf(key -> key.contains(marker) || key.contains("doppel-avatar-"));
        if (SkillService.INSTANCE != null) {
            SkillService.INSTANCE.invalidateCache();
        }
    }
}
