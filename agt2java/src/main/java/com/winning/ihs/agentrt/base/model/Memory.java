package com.winning.ihs.agentrt.base.model;

import com.winning.ihs.agentrt.core.memory.MemoryType;
import com.winning.ihs.agentrt.core.memory.model.MemoryStatus;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.concurrent.ThreadLocalRandom;

@Entity
@Table(name = "agentrt_memory", indexes = {
    @Index(name = "idx_memory_user_ws", columnList = "user_id, workspace_scope"),
    @Index(name = "idx_memory_type", columnList = "memory_type"),
    @Index(name = "idx_memory_status", columnList = "status")
})
public class Memory {

    @Id
    @Column(name = "id", length = 20)
    private String id;

    @Column(name = "user_id", nullable = false, length = 64)
    private String userId;

    @Column(name = "workspace_scope", length = 255)
    private String workspaceScope = "";

    @Column(name = "memory_type", nullable = false, length = 32)
    private String memoryType;

    @Column(name = "content", nullable = false, columnDefinition = "TEXT")
    private String content;

    @Column(name = "embedding", columnDefinition = "vector(1024)")
    private float[] embeddingVector;

    @Column(name = "confidence")
    private Double confidence = 1.0;

    @Column(name = "status", length = 16)
    private String status = "ACTIVE";

    @Column(name = "metadata", columnDefinition = "JSONB")
    private String metadata;

    @Column(name = "created_at", nullable = false, columnDefinition = "TIMESTAMP(6) WITH TIME ZONE")
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false, columnDefinition = "TIMESTAMP(6) WITH TIME ZONE")
    private Instant updatedAt;

    // --- ID 生成 ---

    /** 生成 20 位随机字符串 ID（62 种字符：0-9 a-z A-Z） */
    public static String generateId() {
        final char[] ALPHANUM = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ".toCharArray();
        StringBuilder sb = new StringBuilder(20);
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        for (int i = 0; i < 20; i++) {
            sb.append(ALPHANUM[rng.nextInt(ALPHANUM.length)]);
        }
        return sb.toString();
    }

    // --- 便捷方法 ---

    public MemoryType getType() {
        return MemoryType.fromString(memoryType);
    }

    public void setType(MemoryType type) {
        this.memoryType = type != null ? type.name() : null;
    }

    /** @deprecated use getMemoryType() or getType() */
    public String getTypeString() {
        return memoryType;
    }

    /** @deprecated path概念已移除，返回 workspaceScope 作为兼容 */
    public String getPath() {
        return workspaceScope;
    }

    /** @deprecated source字段已移除，从metadata中提取或返回null */
    public String getSource() {
        return null;
    }

    public MemoryStatus getStatusEnum() {
        return MemoryStatus.fromString(status);
    }

    public void setStatusEnum(MemoryStatus s) {
        this.status = s != null ? s.name() : "ACTIVE";
    }

    public boolean isActive() {
        return MemoryStatus.ACTIVE.equals(getStatusEnum());
    }

    @PrePersist
    void prePersist() {
        Instant now = Instant.now();
        if (id == null) id = generateId();
        if (createdAt == null) createdAt = now;
        if (updatedAt == null) updatedAt = now;
        if (status == null) status = "ACTIVE";
        if (confidence == null) confidence = 1.0;
        if (workspaceScope == null) workspaceScope = "";
    }

    @PreUpdate
    void preUpdate() {
        updatedAt = Instant.now();
    }

    // --- Getters/Setters ---

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public String getWorkspaceScope() { return workspaceScope; }
    public void setWorkspaceScope(String workspaceScope) { this.workspaceScope = workspaceScope; }
    public String getMemoryType() { return memoryType; }
    public void setMemoryType(String memoryType) { this.memoryType = memoryType; }
    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
    public float[] getEmbeddingVector() { return embeddingVector; }
    public void setEmbeddingVector(float[] embeddingVector) { this.embeddingVector = embeddingVector; }
    public Double getConfidence() { return confidence; }
    public void setConfidence(Double confidence) { this.confidence = confidence; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getMetadata() { return metadata; }
    public void setMetadata(String metadata) { this.metadata = metadata; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
