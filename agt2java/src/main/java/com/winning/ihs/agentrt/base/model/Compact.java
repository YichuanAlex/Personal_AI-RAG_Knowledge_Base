package com.winning.ihs.agentrt.base.model;

import com.winning.ihs.agentrt.base.convert.Char19TimestampConverter;
import jakarta.persistence.*;

/**
 * agentrt_compact 表行模型 — 每个会话一行压缩上下文。
 */
@Entity
@Table(name = "agentrt_compact")
public class Compact {

    @Id
    @Column(name = "session_id", columnDefinition = "TEXT")
    private String sessionId;

    @Column(name = "compact_data", nullable = false, columnDefinition = "TEXT")
    private String compactData;

    @Column(name = "last_covered_msg_id", columnDefinition = "TEXT")
    private String lastCoveredMsgId;

    @Column(nullable = false)
    private int layer;

    @Column(name = "token_count", nullable = false)
    private int tokenCount;

    @Convert(converter = Char19TimestampConverter.class)
    @Column(name = "compact_at", nullable = false, columnDefinition = "CHAR(19)")
    private Long compactAt;

    @Convert(converter = Char19TimestampConverter.class)
    @Column(name = "created_at", nullable = false, columnDefinition = "CHAR(19)")
    private Long createdAt;

    @Convert(converter = Char19TimestampConverter.class)
    @Column(name = "updated_at", nullable = false, columnDefinition = "CHAR(19)")
    private Long updatedAt;

    public Compact() { }

    public String getSessionId() { return sessionId; }
    public void setSessionId(String sessionId) { this.sessionId = sessionId; }
    public String getCompactData() { return compactData; }
    public void setCompactData(String compactData) { this.compactData = compactData; }
    public String getLastCoveredMsgId() { return lastCoveredMsgId; }
    public void setLastCoveredMsgId(String lastCoveredMsgId) { this.lastCoveredMsgId = lastCoveredMsgId; }
    public int getLayer() { return layer; }
    public void setLayer(int layer) { this.layer = layer; }
    public int getTokenCount() { return tokenCount; }
    public void setTokenCount(int tokenCount) { this.tokenCount = tokenCount; }
    public Long getCompactAt() { return compactAt; }
    public void setCompactAt(Long compactAt) { this.compactAt = compactAt; }
    public Long getCreatedAt() { return createdAt; }
    public void setCreatedAt(Long createdAt) { this.createdAt = createdAt; }
    public Long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Long updatedAt) { this.updatedAt = updatedAt; }
}