package com.winning.ihs.agentrt.core.skills;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.asset.dgspace.DgspaceService;
import com.winning.ihs.agentrt.asset.bundle.BundleAssets;
import com.winning.ihs.agentrt.asset.agent.Agent;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.avatar.Avatar;
import com.winning.ihs.agentrt.asset.group.GroupSeat;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 技能服务 — 数字空间 v3：按会话 Scope 从 {@link RuntimeAssetsLoader} 加载 Skills。
 */
@Service
public class SkillService {

    public static volatile SkillService INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(SkillService.class);

    private final ConcurrentHashMap<String, LinkedHashMap<String, SkillInfo>> cacheByScope = new ConcurrentHashMap<>();

    public SkillService() {
        INSTANCE = this;
    }

    public List<SkillInfo> listSkills() {
        GroupSeat seat = GroupSeat.current();
        if (seat != null) {
            return listSkillsFor(seat);
        }
        Avatar avatar = Avatar.current();
        if (avatar != null) {
            return listSkillsFor(avatar);
        }
        Agent agent = Agent.current();
        if (agent != null) {
            return listSkillsFor(agent);
        }
        return listSkillsForAssets(currentMergedAssets());
    }

    public List<SkillInfo> listSkillsFor(GroupSeat seat) {
        if (!DgspaceService.isEnabled() || seat == null) {
            return List.of();
        }
        return SkillFmt.filterByAgent(seat.assets().skills(), seat.info().getName());
    }

    public List<SkillInfo> listSkillsFor(Avatar avatar) {
        if (!DgspaceService.isEnabled() || avatar == null) {
            return List.of();
        }
        return SkillFmt.filterByAgent(avatar.assets().skills(), avatar.name());
    }

    /**
     * 按运行时 Agent 加载技能（policy + SKILL.md 声明层过滤）。
     */
    public List<SkillInfo> listSkillsFor(Agent agent) {
        if (!DgspaceService.isEnabled() || agent == null) {
            return List.of();
        }
        return SkillFmt.filterByAgent(agent.assets().skills(), agent.name());
    }

    /**
     * 按智能体/分身绑定的 bundle 根加载技能（供 UI 下拉，不依赖会话 DgSpaceRef）。
     */
    public List<SkillInfo> listSkillsForAgent(AgentInfo agent) {
        if (!DgspaceService.isEnabled() || agent == null) {
            return List.of();
        }
        return SkillFmt.filterByAgent(Avatar.assetsFor(agent).skills(), agent.getName());
    }

    private List<SkillInfo> listSkillsForAssets(BundleAssets assets) {
        if (!DgspaceService.isEnabled() || assets == null) {
            return List.of();
        }
        String scopeKey = assets.bundleId();
        LinkedHashMap<String, SkillInfo> cached = cacheByScope.get(scopeKey);
        if (cached != null) {
            return new ArrayList<>(cached.values());
        }
        LinkedHashMap<String, SkillInfo> built = buildSkillCache(assets);
        cacheByScope.put(scopeKey, built);
        registerSlashCommands(built);
        log.info("Loaded {} skills for scope {}", built.size(), scopeKey);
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
        BundleAssets assets = currentMergedAssets();
        String scopeKey = assets.bundleId();
        return cacheByScope.computeIfAbsent(scopeKey, k -> {
            LinkedHashMap<String, SkillInfo> built = buildSkillCache(assets);
            registerSlashCommands(built);
            return built;
        });
    }

    private BundleAssets currentMergedAssets() {
        if (!DgspaceService.isEnabled()) {
            return BundleAssets.empty("empty");
        }
        return Avatar.currentMergedAssets();
    }

    private LinkedHashMap<String, SkillInfo> buildSkillCache(BundleAssets assets) {
        LinkedHashMap<String, SkillInfo> cache = new LinkedHashMap<>();
        for (SkillInfo skill : assets.skills()) {
            if (cache.containsKey(skill.getName())) {
                log.warn("Duplicate skill name '{}': existing={}, skipping={}",
                        skill.getName(), cache.get(skill.getName()).getDirectory(), skill.getDirectory());
            } else {
                cache.put(skill.getName(), skill);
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
