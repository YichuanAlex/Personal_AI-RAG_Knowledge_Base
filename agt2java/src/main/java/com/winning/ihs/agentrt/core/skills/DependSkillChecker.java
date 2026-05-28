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
 * 技能依赖状态检查服务 — 检查 MCP 服务和前置技能的可用性。
 * <p>
 * 策略 C（可选增强提示）：
 * requires_mcp / requires_skill 声明不做入口门槛，仅返回检查结果供
 * SkillMDInjector 生成 XML 依赖声明片段（available/missing 状态标注），
 * 注入到 SkillTool 输出中供 LLM 自行判断依赖是否可用。
 * <p>
 * Spring Bean（@Component），构造时设置全局 INSTANCE 供非 Spring 管理的代码访问。
 */
@Component
public class DependSkillChecker {

    /** 全局单例引用 — 供 SkillTool 等非 Spring 组件直接访问 */
    public static volatile DependSkillChecker INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(DependSkillChecker.class);

    /** 构造时注册全局单例 */
    public DependSkillChecker() { INSTANCE = this; }

    /**
     * 检查 MCP 依赖 — 对比技能声明的 requires_mcp 列表与当前已连接的 MCP 服务。
     *
     * @param skill 待检查的技能
     * @return 每个 MCP 依赖的状态列表；无 MCP 依赖时返回空列表
     */
    public List<DependencyStatus> checkMcpDependencies(SkillInfo skill) {
        List<String> requiresMcp = skill.getMetadata().getRequiresMcp();
        if (requiresMcp.isEmpty()) return List.of();

        // 获取当前所有已连接的 MCP 服务名称
        Set<String> connectedNames = getConnectedMcpNames();

        List<DependencyStatus> result = new ArrayList<>();
        for (String mcpName : requiresMcp) {
            // 已连接 → available，未连接 → missing
            String status = connectedNames.contains(mcpName) ? "available" : "missing";
            result.add(new DependencyStatus(mcpName, status, null));
        }
        return result;
    }

    /**
     * 检查前置技能依赖 — 对比技能声明的 requires_skill 列表与已发现的技能注册表。
     *
     * @param skill 待检查的技能
     * @return 每个前置技能的状态列表（available 时附带 description）；无技能依赖时返回空列表
     */
    public List<DependencyStatus> checkSkillDependencies(SkillInfo skill) {
        List<String> requiresSkill = skill.getMetadata().getRequiresSkill();
        if (requiresSkill.isEmpty()) return List.of();

        List<DependencyStatus> result = new ArrayList<>();
        for (String skillName : requiresSkill) {
            SkillInfo dep = getSkillByName(skillName);
            if (dep != null) {
                // 依赖技能已加载 → available，附带其描述供 LLM 参考
                result.add(new DependencyStatus(skillName, "available", dep.getDescription()));
            } else {
                // 依赖技能未找到 → missing
                result.add(new DependencyStatus(skillName, "missing", null));
            }
        }
        return result;
    }

    /**
     * 综合检查 — 一次性检查 MCP 依赖 + 前置技能依赖 + 生成模型推荐 XML。
     *
     * @param skill 待检查的技能
     * @return 聚合了所有依赖状态和模型推荐的 DependCheckResult
     */
    public DependCheckResult checkAll(SkillInfo skill) {
        return DependCheckResult.builder()
                .mcpStatuses(checkMcpDependencies(skill))
                .skillStatuses(checkSkillDependencies(skill))
                .modelHint(SkillMDInjector.modelHint(skill.getMetadata()))
                .build();
    }

    // --- 辅助方法 ---

    /**
     * 获取当前已连接的 MCP 服务名称集合。
     * 通过 McpClientService 全局单例获取其 statusMap，过滤 status="connected" 的条目。
     *
     * @return 已连接的 MCP 服务名称集合；McpClientService 未初始化时返回空集合
     */
    private Set<String> getConnectedMcpNames() {
        if (McpClientService.INSTANCE == null) return Set.of();
        return McpClientService.INSTANCE.getStatusMap().entrySet().stream()
                .filter(e -> "connected".equals(e.getValue()))
                .map(Map.Entry::getKey)
                .collect(Collectors.toSet());
    }

    /**
     * 按名称获取已加载的技能 — 通过 SkillService 全局单例查询。
     *
     * @param name 技能名称
     * @return 匹配的 SkillInfo；未找到或 SkillService 未初始化时返回 null
     */
    private SkillInfo getSkillByName(String name) {
        if (SkillService.INSTANCE == null) return null;
        return SkillService.INSTANCE.getSkill(name);
    }
}