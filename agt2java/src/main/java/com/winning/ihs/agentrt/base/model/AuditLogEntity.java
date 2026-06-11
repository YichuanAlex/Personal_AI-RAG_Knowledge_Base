package com.winning.ihs.agentrt.base.model;

import com.winning.ihs.agentrt.base.convert.Char19TimestampConverter;
import jakarta.persistence.*;

/**
 * 旁路审计日志实体 — 仅用于 Hibernate DDL 自动建表。
 * 实际数据操作走 MyBatis MemoryMapper，使用 AuditLog.AuditRecord DTO。
 */
@Entity
@Table(name = "agentrt_audit_log", indexes = {
        @Index(name = "idx_audit_user_id", columnList = "user_id"),
        @Index(name = "idx_audit_timestamp", columnList = "timestamp")
})
public class AuditLogEntity {

    @Id
    @Column(columnDefinition = "TEXT")
    private String id;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String operation;

    @Column(columnDefinition = "TEXT")
    private String directory;

    @Column(name = "user_id", columnDefinition = "TEXT")
    private String userId;

    @Column(columnDefinition = "TEXT")
    private String path;

    @Column(columnDefinition = "TEXT")
    private String source;

    @Column(columnDefinition = "FLOAT")
    private Double confidence;

    @Column(name = "content_snippet", columnDefinition = "TEXT")
    private String contentSnippet;

    @Convert(converter = Char19TimestampConverter.class)
    @Column(nullable = false, columnDefinition = "CHAR(19)")
    private Long timestamp;

    public AuditLogEntity() { }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getOperation() { return operation; }
    public void setOperation(String operation) { this.operation = operation; }
    public String getDirectory() { return directory; }
    public void setDirectory(String directory) { this.directory = directory; }
    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public String getPath() { return path; }
    public void setPath(String path) { this.path = path; }
    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }
    public Double getConfidence() { return confidence; }
    public void setConfidence(Double confidence) { this.confidence = confidence; }
    public String getContentSnippet() { return contentSnippet; }
    public void setContentSnippet(String contentSnippet) { this.contentSnippet = contentSnippet; }
    public Long getTimestamp() { return timestamp; }
    public void setTimestamp(Long timestamp) { this.timestamp = timestamp; }
}