package com.winning.ihs.agentrt.core.skills;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.bundle.BundleEntry;
import com.winning.ihs.agentrt.core.bundle.BundleRef;
import com.winning.ihs.agentrt.core.bundle.BundleScopeService;
import com.winning.ihs.agentrt.core.bundle.BundleRuntime;
import com.winning.ihs.agentrt.core.bundle.ScopedBundle;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.dgspace.DgSpaceRuntimeContext;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 技能服务 — 数字空间 v3：按会话 Scope 从 {@link BundleScopeService} 加载 Skills。
 */
@Service
public class SkillService {

    public static volatile SkillService INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(SkillService.class);

    private final SkillFileParser fileParser;
    private final BundleScopeService resourceScopeService;
    private final ConcurrentHashMap<String, LinkedHashMap<String, SkillInfo>> cacheByScope = new ConcurrentHashMap<>();

    public SkillService(SkillFileParser fileParser, BundleScopeService resourceScopeService) {
        this.fileParser = fileParser;
        this.resourceScopeService = resourceScopeService;
        INSTANCE = this;
    }

    public List<SkillInfo> listSkills() {
        return listSkillsForBundle(resourceScopeService.getCurrentBundle());
    }

    /**
     * 按智能体/分身绑定的 bundle 根加载技能（供 UI 下拉，不依赖会话 DgSpaceRef）。
     */
    public List<SkillInfo> listSkillsForAgent(AgentInfo agent) {
        if (!BundleRuntime.isDgSpaceEnabled()) {
            return List.of();
        }
        List<BundleRef> roots = DgSpaceRuntimeContext.resolveBundleRefsForAgentInfo(
                agent, RequestCtx.currentUserId());
        return listSkillsForBundle(resourceScopeService.getBundle(roots));
    }

    private List<SkillInfo> listSkillsForBundle(ScopedBundle bundle) {
        if (!BundleRuntime.isDgSpaceEnabled()) {
            return List.of();
        }
        LinkedHashMap<String, SkillInfo> cached = cacheByScope.get(bundle.scopeKey());
        if (cached != null) {
            return new ArrayList<>(cached.values());
        }
        LinkedHashMap<String, SkillInfo> built = buildSkillCache(bundle);
        cacheByScope.put(bundle.scopeKey(), built);
        registerSlashCommands(built);
        log.info("Loaded {} skills for scope {}", built.size(), bundle.scopeKey());
        return new ArrayList<>(built.values());
    }

    public SkillInfo getSkill(String name) {
        if (name == null) {
            return null;
        }
        LinkedHashMap<String, SkillInfo> cache = cacheForCurrentScope();
        return cache.get(name);
    }

    public void invalidateCache() {
        cacheByScope.clear();
        if (SlashSkillRegistry.INSTANCE != null) {
            SlashSkillRegistry.INSTANCE.register(List.of());
        }
    }

    public Set<String> getConnectedMcpNames() {
        return SkillUtils.getConnectedMcpNames();
    }

    private LinkedHashMap<String, SkillInfo> cacheForCurrentScope() {
        ScopedBundle bundle = resourceScopeService.getCurrentBundle();
        return cacheByScope.computeIfAbsent(bundle.scopeKey(), k -> {
            LinkedHashMap<String, SkillInfo> built = buildSkillCache(bundle);
            registerSlashCommands(built);
            return built;
        });
    }

    private LinkedHashMap<String, SkillInfo> buildSkillCache(ScopedBundle bundle) {
        LinkedHashMap<String, SkillInfo> cache = new LinkedHashMap<>();
        for (BundleEntry entry : bundle.skillEntries()) {
            try {
                SkillInfo skill = fileParser.loadSkillFile(entry.getFilePath(), entry.getBundleId());
                if (cache.containsKey(skill.getName())) {
                    log.warn("Duplicate skill name '{}': existing={}, skipping={}",
                            skill.getName(), cache.get(skill.getName()).getDirectory(), skill.getDirectory());
                } else {
                    cache.put(skill.getName(), skill);
                }
            } catch (SkillErrors.InvalidError | SkillErrors.NameMismatchError e) {
                log.warn("Invalid digital space skill {}: {}", entry.getFilePath(), e.getMessage());
            } catch (Exception e) {
                log.warn("Failed to load digital space skill {}: {}", entry.getFilePath(), e.getMessage());
            }
        }
        return cache;
    }

    private static void registerSlashCommands(LinkedHashMap<String, SkillInfo> cache) {
        try {
            SlashSkillRegistry.INSTANCE.register(new ArrayList<>(cache.values()));
        } catch (Exception ignored) {
            // SlashSkillRegistry 可能尚未初始化
        }
    }
}
