package com.winning.ihs.agentrt.base.model;

import com.winning.ihs.agentrt.base.convert.Char19TimestampConverter;
import jakarta.persistence.*;

/**
 * 交互请求模型 — 对应 agentrt_interact 表。
 */
@Entity
@Table(name = "agentrt_interact", indexes = {
        @Index(name = "idx_agentrt_interact_session", columnList = "session_id, status")
})
public class Interact {
    @Id
    @Column(name = "request_id", columnDefinition = "TEXT")
    private String requestId;

    @Column(name = "session_id", nullable = false, columnDefinition = "TEXT")
    private String sessionId;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String type;

    @Column(name = "surface_id", columnDefinition = "TEXT")
    private String surfaceId;

    @Column(nullable = false, columnDefinition = "TEXT DEFAULT '{}'")
    private String payload;

    @Column(name = "tool_context", columnDefinition = "TEXT")
    private String toolContext;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String status;

    @Convert(converter = Char19TimestampConverter.class)
    @Column(name = "created_at", nullable = false, columnDefinition = "CHAR(19)")
    private Long createdAt;

    @Convert(converter = Char19TimestampConverter.class)
    @Column(name = "timeout_at", columnDefinition = "CHAR(19)")
    private Long timeoutAt;

    @Column(name = "reply_data", columnDefinition = "TEXT")
    private String replyData;

    @Convert(converter = Char19TimestampConverter.class)
    @Column(name = "replied_at", columnDefinition = "CHAR(19)")
    private Long repliedAt;

    public Interact() { }

    public String getRequestId() { return requestId; }
    public void setRequestId(String requestId) { this.requestId = requestId; }
    public String getSessionId() { return sessionId; }
    public void setSessionId(String sessionId) { this.sessionId = sessionId; }
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public String getSurfaceId() { return surfaceId; }
    public void setSurfaceId(String surfaceId) { this.surfaceId = surfaceId; }
    public String getPayload() { return payload; }
    public void setPayload(String payload) { this.payload = payload; }
    public String getToolContext() { return toolContext; }
    public void setToolContext(String toolContext) { this.toolContext = toolContext; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Long getCreatedAt() { return createdAt; }
    public void setCreatedAt(Long createdAt) { this.createdAt = createdAt; }
    public Long getTimeoutAt() { return timeoutAt; }
    public void setTimeoutAt(Long timeoutAt) { this.timeoutAt = timeoutAt; }
    public String getReplyData() { return replyData; }
    public void setReplyData(String replyData) { this.replyData = replyData; }
    public Long getRepliedAt() { return repliedAt; }
    public void setRepliedAt(Long repliedAt) { this.repliedAt = repliedAt; }
}
