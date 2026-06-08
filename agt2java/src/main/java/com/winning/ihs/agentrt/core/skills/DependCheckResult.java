package com.winning.ihs.agentrt.core.skills;

import java.util.Collections;
import java.util.List;

/**
    * 依赖检查结果 — 聚合 MCP 依赖状态、前置技能依赖状态和模型推荐提示
    * <p>
    * 由 DependSkillChecker.checkAll() 生成，包含三类信息：
    * <ul>
    * <li>mcpStatuses — 每个 MCP 依赖的 available/missing 状态</li>
    * <li>skillStatuses — 每个前置技能依赖的 available/missing 状态（含 description）</li>
    * <li>modelHint — 由 SkillMDInjector.modelHint() 生成的模型推荐 XML 片段</li>
    * </ul>
    * 通过 Builder 构建，构造后所有字段不可变（列表使用 unmodifiableList 包装）
 */
public final class DependCheckResult {

    /** MCP 依赖状态列表 — 每个元素对应 requires_mcp 中的一个 MCP 服务 */
    private final List<DependencyStatus> mcpStatuses;
    /** 前置技能依赖状态列表 — 每个元素对应 requires_skill 中的一个技能 */
    private final List<DependencyStatus> skillStatuses;
    /** 模型推荐 XML 片段 — 由 SkillMDInjector.modelHint() 生成，null 表示无模型推荐 */
    private final String modelHint;

    private DependCheckResult(Builder builder) {
        // 防御性包装：null 视为空列表，非 null 包装为不可变列表
        this.mcpStatuses = builder.mcpStatuses != null
                ? Collections.unmodifiableList(builder.mcpStatuses) : Collections.emptyList();
        this.skillStatuses = builder.skillStatuses != null
                ? Collections.unmodifiableList(builder.skillStatuses) : Collections.emptyList();
        this.modelHint = builder.modelHint;
    }

    /** 获取 MCP 依赖状态列表（不可变） */
    public List<DependencyStatus> getMcpStatuses() { return mcpStatuses; }
    /** 获取前置技能依赖状态列表（不可变） */
    public List<DependencyStatus> getSkillStatuses() { return skillStatuses; }
    /** 获取模型推荐 XML 片段，可能为 null */
    public String getModelHint() { return modelHint; }

    public static Builder builder() { return new Builder(); }

    /**
        * DependCheckResult 构建器 — 链式设置三类依赖信息后 build()
     */
    public static class Builder {
        private List<DependencyStatus> mcpStatuses;
        private List<DependencyStatus> skillStatuses;
        private String modelHint;

        public Builder mcpStatuses(List<DependencyStatus> mcpStatuses) {
            this.mcpStatuses = mcpStatuses; return this;
        }
        public Builder skillStatuses(List<DependencyStatus> skillStatuses) {
            this.skillStatuses = skillStatuses; return this;
        }
        public Builder modelHint(String modelHint) {
            this.modelHint = modelHint; return this;
        }

        public DependCheckResult build() { return new DependCheckResult(this); }
    }

    @Override
    public String toString() {
        return "DependencyCheckResult{mcpStatuses=" + mcpStatuses.size()
                + ", skillStatuses=" + skillStatuses.size()
                + ", modelHint=" + (modelHint != null ? "present" : "null") + "}";
    }
}