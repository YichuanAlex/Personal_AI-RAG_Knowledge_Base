package com.winning.ihs.agentrt.asset.bundle;

import com.winning.ihs.agentrt.asset.space.DgspaceService;
import com.winning.ihs.agentrt.core.skills.SkillInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 运行时已加载技能名索引 — 对比磁盘扫描结果，供管理页展示「是否已加载」。
 */
public final class RuntimeSkillIndex {

    private static final Logger log = LoggerFactory.getLogger(RuntimeSkillIndex.class);

    private RuntimeSkillIndex() {}

    /**
     * @param userCode 非空时仅索引该用户 doppel 仓；为空时索引全部 doppel 用户
     */
    public static Set<String> loadedSkillNames(String userCode) {
        if (!DgspaceService.isEnabled()) {
            return Set.of();
        }
        try {
            List<BundleRef> refs = BundleRootResolver.resolveCatalogBundleRefs(userCode);
            LinkedHashSet<String> names = new LinkedHashSet<>();
            for (BundleRef ref : refs) {
                BundleAssets assets = BundleService.load(ref);
                for (SkillInfo skill : assets.skills()) {
                    if (skill.getName() != null && !skill.getName().isBlank()) {
                        names.add(skill.getName().trim());
                    }
                }
            }
            return Set.copyOf(names);
        } catch (IOException e) {
            log.warn("Failed to index runtime skills: {}", e.getMessage());
            return Set.of();
        }
    }
}
