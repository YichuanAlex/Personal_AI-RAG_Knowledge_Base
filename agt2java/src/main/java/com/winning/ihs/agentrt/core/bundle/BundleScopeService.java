package com.winning.ihs.agentrt.core.bundle;

import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.McpConfig;
import com.winning.ihs.agentrt.core.dgspace.DgSpaceRuntimeContext;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import com.winning.ihs.agentrt.core.skills.SkillService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
    * 数字空间 v3 — 按会话 Scope 加载并缓存 ScopedBundle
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

    public ScopedBundle getBundleForAgent(AgentInfo agent) {
        return getBundle(DgSpaceRuntimeContext.resolveBundleRefsForAgent(agent));
    }

    public Set<String> getCurrentMcpServerNames() {
        return getCurrentBundle().mcpServerNames();
    }

    public Set<String> getMcpServerNamesForAgent(AgentInfo agent) {
        return getBundleForAgent(agent).mcpServerNames();
    }

    /** 连接当前 Scope 内（含 platform YAML）尚未连接的 MCP */
    public void ensureScopeMcpsConnected() {
        ensureScopeMcpsConnected(null);
    }

    /** 连接 Scope 内 MCP；传入 agent 时保证扫描 {@code agents/{id}/.agent/mcp/} */
    public void ensureScopeMcpsConnected(AgentInfo agent) {
        if (McpClientService.INSTANCE == null) {
            return;
        }
        ScopedBundle bundle = agent != null ? getBundleForAgent(agent) : getCurrentBundle();
        if (bundle.mcps().isEmpty()) {
            log.warn("No MCP definitions in scope scopeKey={} (agent={})",
                    bundle.scopeKey(), agent != null ? agent.getName() : "-");
        }
        for (BundleMcpLoader.McpResource resource : bundle.mcps()) {
            String name = resource.name();
            McpConfig config = resource.config();
            AgentRTProp.INSTANCE.getMcp().put(name, config);
            if (!config.isEnabled()) {
                McpClientService.INSTANCE.getStatusMap().putIfAbsent(name, "disabled");
                continue;
            }
            if ("connected".equals(McpClientService.INSTANCE.getStatusMap().get(name))) {
                continue;
            }
            try {
                McpClientService.INSTANCE.connect(name);
                log.info("Connected scoped MCP {} from {}", name, resource.bundleId());
            } catch (Exception e) {
                log.warn("Failed to connect scoped MCP {}: {}", name, e.getMessage());
            }
        }
    }

    public void invalidateAll() {
        cache.clear();
        if (SkillService.INSTANCE != null) {
            SkillService.INSTANCE.invalidateCache();
        }
    }

    public void invalidateByBundleId(String bundleId) {
        if (bundleId == null || bundleId.isBlank()) {
            return;
        }
        cache.keySet().removeIf(key -> key.equals(bundleId) || key.contains(bundleId));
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
