package com.winning.ihs.agentrt.core.skills;

import java.util.Objects;

/**
 * 依赖状态 — 单个依赖项（MCP 服务或技能）的可用性状态。
 * 构造后不可变。
 */
public final class DependencyStatus {

    private final String name;        // 依赖名称（MCP 服务名或技能名）
    private final String status;      // "available" 或 "missing"
    private final String description; // 可用时为技能描述，不可用时为 null

    public DependencyStatus(String name, String status, String description) {
        this.name = name;
        this.status = status;
        this.description = description;
    }

    public String getName() { return name; }
    public String getStatus() { return status; }
    public String getDescription() { return description; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof DependencyStatus)) return false;
        DependencyStatus that = (DependencyStatus) o;
        return Objects.equals(name, that.name) && Objects.equals(status, that.status);
    }

    @Override
    public int hashCode() { return Objects.hash(name, status); }

    @Override
    public String toString() {
        return "DependencyStatus{name=" + name + ", status=" + status
                + ", description=" + description + "}";
    }
}