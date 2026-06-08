package com.winning.ihs.agentrt.core.skills;

import java.util.Objects;

/**
    * 依赖状态 — 单个依赖项（MCP 服务或前置技能）的可用性状态
    * <p>
    * 由 DependSkillChecker 在检查 MCP/技能依赖时创建
    * 被 SkillMDInjector 用于生成 XML 依赖声明片段（available/missing 状态标注）
    * <p>
    * 构造后不可变
 */
public final class DependencyStatus {

    /** 依赖名称 — MCP 服务名（如 "chrome-devtools"）或技能名（如 "agentrt-devctl"） */
    private final String name;
    /** 可用状态 — "available"（已连接/已加载）或 "missing"（未找到） */
    private final String status;
    /** 附加描述 — 仅当依赖为技能且可用时，存储该技能的 description；其他情况为 null */
    private final String description;

    /**
        * @param name        依赖名称
        * @param status      "available" 或 "missing"
        * @param description 技能描述（仅技能依赖可用时传入）
     */
    public DependencyStatus(String name, String status, String description) {
        this.name = name;
        this.status = status;
        this.description = description;
    }

    public String getName() { return name; }
    public String getStatus() { return status; }
    public String getDescription() { return description; }

    /** equals 基于 name + status — 同名同状态视为相同依赖状态 */
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof DependencyStatus)) return false;
        DependencyStatus that = (DependencyStatus) o;
        return Objects.equals(name, that.name) && Objects.equals(status, that.status);
    }

    /** hashCode 与 equals 对齐，基于 name + status */
    @Override
    public int hashCode() { return Objects.hash(name, status); }

    @Override
    public String toString() {
        return "DependencyStatus{name=" + name + ", status=" + status
                + ", description=" + description + "}";
    }
}