package com.winning.ihs.agentrt.core.skills;

import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 技能依赖状态检查服务 — 检查 MCP 和前置技能的可用性。
 * 策略 C：仅返回检查结果供 SkillMetadataInjector 生成声明 XML，不做自动加载。
 */
@Component
public class SkillDependencyChecker {

    public static volatile SkillDependencyChecker INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(SkillDependencyChecker.class);

    public SkillDependencyChecker() { INSTANCE = this; }

    /** 检查 MCP 依赖 — 返回每个依赖的可用状态 */
    public List<DependencyStatus> checkMcpDependencies(SkillInfo skill) {
        List<String> requiresMcp = skill.getMetadata().getRequiresMcp();
        if (requiresMcp.isEmpty()) return List.of();

        Set<String> connectedNames = getConnectedMcpNames();

        List<DependencyStatus> result = new ArrayList<>();
        for (String mcpName : requiresMcp) {
            String status = connectedNames.contains(mcpName) ? "available" : "missing";
            result.add(new DependencyStatus(mcpName, status, null));
        }
        return result;
    }

    /** 检查前置技能依赖 — 返回每个依赖的可用状态 + description */
    public List<DependencyStatus> checkSkillDependencies(SkillInfo skill) {
        List<String> requiresSkill = skill.getMetadata().getRequiresSkill();
        if (requiresSkill.isEmpty()) return List.of();

        List<DependencyStatus> result = new ArrayList<>();
        for (String skillName : requiresSkill) {
            SkillInfo dep = getSkillByName(skillName);
            if (dep != null) {
                result.add(new DependencyStatus(skillName, "available", dep.getDescription()));
            } else {
                result.add(new DependencyStatus(skillName, "missing", null));
            }
        }
        return result;
    }

    /** 综合检查 — 返回 DependencyCheckResult */
    public DependencyCheckResult checkAll(SkillInfo skill) {
        return DependencyCheckResult.builder()
                .mcpStatuses(checkMcpDependencies(skill))
                .skillStatuses(checkSkillDependencies(skill))
                .modelHint(SkillMetadataInjector.modelHint(skill.getMetadata()))
                .build();
    }

    // --- 辅助方法 ---
    private Set<String> getConnectedMcpNames() {
        if (McpClientService.INSTANCE == null) return Set.of();
        return McpClientService.INSTANCE.getStatusMap().entrySet().stream()
                .filter(e -> "connected".equals(e.getValue()))
                .map(Map.Entry::getKey)
                .collect(Collectors.toSet());
    }

    private SkillInfo getSkillByName(String name) {
        if (SkillService.INSTANCE == null) return null;
        return SkillService.INSTANCE.getSkill(name);
    }
}