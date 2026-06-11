package com.winning.ihs.agentrt.base.model;

import com.winning.ihs.agentrt.core.project.Instance;
import com.winning.ihs.agentrt.base.convert.Char19TimestampConverter;
import jakarta.persistence.*;

import java.nio.file.Paths;

/**
 * Session 模型 — 表示一个对话 session，包含用户、项目、标题、fork 关系等信息。
 */
@Entity
@Table(name = "agentrt_session", indexes = {
        @Index(name = "idx_agentrt_session_user", columnList = "user_id, status, updated_at DESC"),
        @Index(name = "idx_agentrt_session_project", columnList = "project_id, directory"),
})
public class Session {
    @Id
    @Column(columnDefinition = "TEXT")
    private String id;

    @Column(name = "user_id", nullable = false, columnDefinition = "TEXT")
    private String userId;

    @Column(name = "project_id", nullable = false, columnDefinition = "TEXT")
    private String projectId;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String directory;

    @Column(nullable = false, columnDefinition = "TEXT DEFAULT ''")
    private String title;

    /** fork 父会话 ID，存于 data JSON（对齐 TS Session.Info.parentID）。 */
    @Transient
    private String parentId;

    @Column(nullable = false)
    private Integer status;

    @Convert(converter = Char19TimestampConverter.class)
    @Column(name = "created_at", nullable = false, columnDefinition = "CHAR(19)")
    private Long createdAt;

    @Convert(converter = Char19TimestampConverter.class)
    @Column(name = "updated_at", nullable = false, columnDefinition = "CHAR(19)")
    private Long updatedAt;

    @Column(columnDefinition = "TEXT")
    private String data;

    public Session() { }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public String getProjectId() { return projectId; }
    public void setProjectId(String projectId) { this.projectId = projectId; }
    public String getDirectory() { return directory; }
    public void setDirectory(String directory) { this.directory = directory; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getParentId() { return parentId; }
    public void setParentId(String parentId) { this.parentId = parentId; }
    public Integer getStatus() { return status; }
    public void setStatus(Integer status) { this.status = status; }
    public Long getCreatedAt() { return createdAt; }
    public void setCreatedAt(Long createdAt) { this.createdAt = createdAt; }
    public Long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Long updatedAt) { this.updatedAt = updatedAt; }
    public String getData() { return data; }
    public void setData(String data) { this.data = data; }

    public String planFile(String slug) {
        long time = (getCreatedAt() != null ? getCreatedAt() : System.currentTimeMillis());
        String safe = slug != null ? slug.replaceAll("[^a-zA-Z0-9_\\-\\u4e00-\\u9fa5]", "_") : "unknown";
        String base = Paths.get(Instance.worktree(), ".agentrt", "plans").toString();
        return Paths.get(base, time + "-" + safe + ".md").toString();
    }
}
