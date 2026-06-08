package com.winning.ihs.agentrt.base.model;

import jakarta.persistence.*;
import java.time.Instant;

/**
    * 已保存的分享模型 — 用户收藏的分享记录
 */
@Entity
@Table(name = "agentrt_share_saved", indexes = {
        @Index(name = "idx_agentrt_share_saved_user", columnList = "user_id")
}, uniqueConstraints = {
        @UniqueConstraint(columnNames = {"user_id", "share_id"})
})
public class ShareSaved {
    @Id
    @Column(columnDefinition = "TEXT")
    private String id;

    @Column(name = "user_id", nullable = false, columnDefinition = "TEXT")
    private String userId;

    @Column(name = "share_id", nullable = false, columnDefinition = "TEXT")
    private String shareId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(columnDefinition = "TEXT")
    private String title;

    public ShareSaved() { }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public String getShareId() { return shareId; }
    public void setShareId(String shareId) { this.shareId = shareId; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
}
