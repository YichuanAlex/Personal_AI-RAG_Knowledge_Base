package com.winning.ihs.agentrt.base.model;

import jakarta.persistence.*;

/**
    * 登录日志模型 — 对应 agentrt_login_log 表
 */
@Entity
@Table(name = "agentrt_login_log", indexes = {
        @Index(name = "idx_login_log_user", columnList = "user_id, created_at DESC"),
        @Index(name = "idx_login_log_created_at", columnList = "created_at")
})
public class LoginLog {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "user_id", nullable = false, columnDefinition = "TEXT")
    private String userId;

    @Column(columnDefinition = "TEXT")
    private String ip;

    @Column(name = "user_agent", columnDefinition = "TEXT")
    private String userAgent;

    @Column(name = "created_at", nullable = false, columnDefinition = "CHAR(19)")
    private Long createdAt;

    public LoginLog() { }

    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }
    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public String getIp() { return ip; }
    public void setIp(String ip) { this.ip = ip; }
    public String getUserAgent() { return userAgent; }
    public void setUserAgent(String userAgent) { this.userAgent = userAgent; }
    public Long getCreatedAt() { return createdAt; }
    public void setCreatedAt(Long createdAt) { this.createdAt = createdAt; }
}
