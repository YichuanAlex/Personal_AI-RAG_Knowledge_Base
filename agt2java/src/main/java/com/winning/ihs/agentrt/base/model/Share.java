package com.winning.ihs.agentrt.base.model;

import jakarta.persistence.*;
import java.time.Instant;

/**
    * 分享模型 — 对应 agentrt_share 表，同时作为 MyBatis ShareMapper 的返回类型
 */
@Entity
@Table(name = "agentrt_share", indexes = {
        @Index(name = "idx_agentrt_share_session", columnList = "session_id"),
        @Index(name = "idx_agentrt_share_user", columnList = "user_id")
})
public class Share {
    @Id
    @Column(columnDefinition = "TEXT")
    private String id;

    @Column(name = "share_code", unique = true, columnDefinition = "TEXT")
    private String shareCode;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String secret;

    @Column(name = "session_id", nullable = false, columnDefinition = "TEXT")
    private String sessionId;

    @Column(name = "user_id", nullable = false, columnDefinition = "TEXT")
    private String userId;

    @Column(name = "message_id", columnDefinition = "TEXT")
    private String messageId;

    @Column(name = "allow_continue_ask", nullable = false)
    private Boolean allowContinueAsk;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public Share() { }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getShareCode() { return shareCode; }
    public void setShareCode(String shareCode) { this.shareCode = shareCode; }
    public String getSecret() { return secret; }
    public void setSecret(String secret) { this.secret = secret; }
    public String getSessionId() { return sessionId; }
    public void setSessionId(String sessionId) { this.sessionId = sessionId; }
    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public String getMessageId() { return messageId; }
    public void setMessageId(String messageId) { this.messageId = messageId; }
    public Boolean getAllowContinueAsk() { return allowContinueAsk; }
    public void setAllowContinueAsk(Boolean allowContinueAsk) { this.allowContinueAsk = allowContinueAsk; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
