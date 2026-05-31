package com.winning.ihs.agentrt.base.model;

import com.winning.ihs.agentrt.base.jpa.Char19TimestampConverter;
import com.winning.ihs.agentrt.core.memory.MemoryAttachment;
import com.winning.ihs.agentrt.core.memory.MemoryType;
import jakarta.persistence.*;

import java.util.List;

/**
 * 记忆模型 — 存储用户的记忆条目。
 * 13字段数据模型：8基础 + 5新增(type · description · confidence · embedding · source)
 */
@Entity
@Table(name = "agentrt_memory", indexes = {
        @Index(name = "idx_memory_dir_user", columnList = "directory, user_id"),
        @Index(name = "idx_memory_type", columnList = "type"),
        @Index(name = "idx_memory_confidence", columnList = "confidence")
}, uniqueConstraints = {
        @UniqueConstraint(name = "uq_memory_dir_user_scope_path",
                columnNames = {"directory", "user_id", "workspace_scope", "path"})
})
public class Memory {
    @Id
    @Column(columnDefinition = "TEXT")
    private String id;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String directory;

    @Column(name = "user_id", columnDefinition = "TEXT")
    private String userId;

    /** 工作空间 scope：''/global、agent:{id}、avatar:{dir} */
    @Column(name = "workspace_scope", nullable = false, columnDefinition = "TEXT")
    private String workspaceScope = "";

    @Column(nullable = false, columnDefinition = "TEXT")
    private String path;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    @Column(name = "content_tokens", columnDefinition = "TEXT")
    private String contentTokens;

    @Column(name = "content_hash", columnDefinition = "TEXT")
    private String contentHash;

    @Convert(converter = Char19TimestampConverter.class)
    @Column(name = "created_at", nullable = false, columnDefinition = "CHAR(19)")
    private Long createdAt;

    @Convert(converter = Char19TimestampConverter.class)
    @Column(name = "updated_at", nullable = false, columnDefinition = "CHAR(19)")
    private Long updatedAt;

    // ── 5新增字段 ──

    @Column(columnDefinition = "TEXT")
    private String type;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(columnDefinition = "FLOAT")
    private Double confidence = 1.0;

    @Column(name = "embedding", columnDefinition = "vector")
    private float[] embeddingVector;

    @Column(columnDefinition = "VARCHAR(20)")
    private String source;

    // ── 多模态附件字段(Phase 8-1) ──

    @Transient
    private List<MemoryAttachment> attachments;

    public static boolean validatePath(String p) {
        if (p == null || p.isEmpty()) return false;
        if (p.equals("MEMORY")) return true;
        if (!p.startsWith("memory/")) return false;
        String rest = p.substring("memory/".length());
        if (rest.length() < 10) return false;
        String datePart = rest.substring(0, 10);
        if (!datePart.matches("\\d{4}-\\d{2}-\\d{2}")) return false;
        if (rest.length() > 10) {
            if (rest.charAt(10) != '-') return false;
            String slug = rest.substring(11);
            if (!slug.matches("[a-z0-9-]+")) return false;
        }
        if (p.contains("/") && !p.equals("memory/" + rest)) return false;
        if (p.contains("..")) return false;
        return true;
    }

    public Memory() { }

    // ── 8基础字段 getter/setter ──

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getDirectory() { return directory; }
    public void setDirectory(String directory) { this.directory = directory; }
    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public String getWorkspaceScope() { return workspaceScope; }
    public void setWorkspaceScope(String workspaceScope) {
        this.workspaceScope = workspaceScope != null ? workspaceScope : "";
    }
    public String getPath() { return path; }
    public void setPath(String path) { this.path = path; }
    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
    public String getContentTokens() { return contentTokens; }
    public void setContentTokens(String contentTokens) { this.contentTokens = contentTokens; }
    public String getContentHash() { return contentHash; }
    public void setContentHash(String contentHash) { this.contentHash = contentHash; }
    public Long getCreatedAt() { return createdAt; }
    public void setCreatedAt(Long createdAt) { this.createdAt = createdAt; }
    public Long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Long updatedAt) { this.updatedAt = updatedAt; }

    // ── 5新增字段 getter/setter ──

    public MemoryType getType() {
        return type != null ? MemoryType.fromString(type) : null;
    }
    public void setType(MemoryType type) { this.type = type != null ? type.name() : null; }
    public String getTypeString() { return type; }
    public void setTypeString(String type) { this.type = type; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public Double getConfidence() { return confidence; }
    public void setConfidence(Double confidence) { this.confidence = confidence; }
    public float[] getEmbedding() { return embeddingVector; }
    public void setEmbedding(float[] embedding) { this.embeddingVector = embedding; }
    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }

    // ── 多模态字段 getter/setter ──
    public List<MemoryAttachment> getAttachments() { return attachments; }
    public void setAttachments(List<MemoryAttachment> attachments) { this.attachments = attachments; }
}
