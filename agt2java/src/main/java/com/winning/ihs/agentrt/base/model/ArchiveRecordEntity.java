package com.winning.ihs.agentrt.base.model;

import com.winning.ihs.agentrt.base.convert.Char19TimestampConverter;
import jakarta.persistence.*;

/**
 * 记忆冷存储归档实体 — 仅用于 Hibernate DDL 自动建表。
 * 实际数据操作走 MyBatis MemoryMapper，使用 ColdStorage.ArchiveRecord DTO。
 */
@Entity
@Table(name = "agentrt_memory_archive", indexes = {
        @Index(name = "idx_archive_user", columnList = "user_id"),
        @Index(name = "idx_archive_archived_at", columnList = "archived_at")
})
public class ArchiveRecordEntity {

    @Id
    @Column(columnDefinition = "TEXT")
    private String id;

    @Column(name = "original_id", columnDefinition = "TEXT")
    private String originalId;

    @Column(name = "original_path", columnDefinition = "TEXT")
    private String originalPath;

    @Column(columnDefinition = "TEXT")
    private String content;

    @Column(columnDefinition = "FLOAT")
    private Double confidence;

    @Column(columnDefinition = "TEXT")
    private String type;

    @Column(columnDefinition = "TEXT")
    private String directory;

    @Column(name = "user_id", columnDefinition = "TEXT")
    private String userId;

    @Column(columnDefinition = "TEXT")
    private String source;

    @Convert(converter = Char19TimestampConverter.class)
    @Column(name = "archived_at", nullable = false, columnDefinition = "CHAR(19)")
    private Long archivedAt;

    public ArchiveRecordEntity() { }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getOriginalId() { return originalId; }
    public void setOriginalId(String originalId) { this.originalId = originalId; }
    public String getOriginalPath() { return originalPath; }
    public void setOriginalPath(String originalPath) { this.originalPath = originalPath; }
    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
    public Double getConfidence() { return confidence; }
    public void setConfidence(Double confidence) { this.confidence = confidence; }
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public String getDirectory() { return directory; }
    public void setDirectory(String directory) { this.directory = directory; }
    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }
    public Long getArchivedAt() { return archivedAt; }
    public void setArchivedAt(Long archivedAt) { this.archivedAt = archivedAt; }
}