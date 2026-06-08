package com.winning.ihs.agentrt.base.model;

import jakarta.persistence.*;

/**
    * 权限模型 — 对应 agentrt_permission 表，存储项目级权限规则集（JSON）
 */
@Entity
@Table(name = "agentrt_permission")
public class Permission {
    @Id
    @Column(name = "project_id", columnDefinition = "TEXT")
    private String projectId;

    @Column(name = "created_at", nullable = false, columnDefinition = "CHAR(19)")
    private Long createdAt;

    @Column(name = "updated_at", nullable = false, columnDefinition = "CHAR(19)")
    private Long updatedAt;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String data;

    public Permission() { }

    public String getProjectId() { return projectId; }
    public void setProjectId(String projectId) { this.projectId = projectId; }
    public Long getCreatedAt() { return createdAt; }
    public void setCreatedAt(Long createdAt) { this.createdAt = createdAt; }
    public Long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Long updatedAt) { this.updatedAt = updatedAt; }
    public String getData() { return data; }
    public void setData(String data) { this.data = data; }
}
