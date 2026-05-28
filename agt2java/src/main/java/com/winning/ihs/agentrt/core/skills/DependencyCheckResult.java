package com.winning.ihs.agentrt.core.skills;

import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * 依赖检查结果 — MCP 依赖状态 + 前置技能依赖状态 + 模型提示。
 * 通过 Builder 构建，构造后不可变。
 */
public final class DependencyCheckResult {

    private final List<DependencyStatus> mcpStatuses;
    private final List<DependencyStatus> skillStatuses;
    private final String modelHint;  // SkillMetadataInjector.modelHint() 生成的 XML

    private DependencyCheckResult(Builder builder) {
        this.mcpStatuses = builder.mcpStatuses != null
                ? Collections.unmodifiableList(builder.mcpStatuses) : Collections.emptyList();
        this.skillStatuses = builder.skillStatuses != null
                ? Collections.unmodifiableList(builder.skillStatuses) : Collections.emptyList();
        this.modelHint = builder.modelHint;
    }

    public List<DependencyStatus> getMcpStatuses() { return mcpStatuses; }
    public List<DependencyStatus> getSkillStatuses() { return skillStatuses; }
    public String getModelHint() { return modelHint; }

    public static Builder builder() { return new Builder(); }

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

        public DependencyCheckResult build() { return new DependencyCheckResult(this); }
    }

    @Override
    public String toString() {
        return "DependencyCheckResult{mcpStatuses=" + mcpStatuses.size()
                + ", skillStatuses=" + skillStatuses.size()
                + ", modelHint=" + (modelHint != null ? "present" : "null") + "}";
    }
}