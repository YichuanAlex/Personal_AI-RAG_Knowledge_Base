package com.winning.ihs.agentrt.base.model;

import com.winning.ihs.agentrt.base.jpa.Char19TimestampConverter;
import jakarta.persistence.*;

/**
 * 记忆模型 — 存储用户的记忆条目。
 */
@Entity
@Table(name = "agentrt_memory", indexes = {
        @Index(name = "idx_memory_dir_user", columnList = "directory, user_id")
}, uniqueConstraints = {
        @UniqueConstraint(name = "uq_memory_dir_user_path", columnNames = {"directory", "user_id", "path"})
})
public class Memory {
    @Id
    @Column(columnDefinition = "TEXT")
    private String id;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String directory;

    @Column(name = "user_id", columnDefinition = "TEXT")
    private String userId;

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

    @Transient
    private float[] embeddingVector;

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

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getDirectory() { return directory; }
    public void setDirectory(String directory) { this.directory = directory; }
    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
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
    public float[] getEmbedding() { return embeddingVector; }
    public void setEmbedding(float[] embedding) { this.embeddingVector = embedding; }
}
