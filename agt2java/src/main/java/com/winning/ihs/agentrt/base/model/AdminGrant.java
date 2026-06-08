package com.winning.ihs.agentrt.base.model;

import jakarta.persistence.*;

/**
    * 管理员授权模型 — 对应 agentrt_admin_grant 表
 */
@Entity
@Table(name = "agentrt_admin_grant")
public class AdminGrant {
    @Id
    @Column(name = "user_id", columnDefinition = "TEXT")
    private String userId;

    @Column(name = "granted_by", columnDefinition = "TEXT")
    private String grantedBy;

    @Column(name = "created_at", nullable = false, columnDefinition = "CHAR(19)")
    private Long createdAt;

    @Column(name = "updated_at", nullable = false, columnDefinition = "CHAR(19)")
    private Long updatedAt;

    public AdminGrant() { }

    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public String getGrantedBy() { return grantedBy; }
    public void setGrantedBy(String grantedBy) { this.grantedBy = grantedBy; }
    public Long getCreatedAt() { return createdAt; }
    public void setCreatedAt(Long createdAt) { this.createdAt = createdAt; }
    public Long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Long updatedAt) { this.updatedAt = updatedAt; }
}
