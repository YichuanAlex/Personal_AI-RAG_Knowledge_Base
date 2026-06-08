package com.winning.ihs.agentrt.base.model;

import jakarta.persistence.*;

/**
    * 定时任务日志模型 — 记录 JobService 执行日志（服务名、级别、消息等）
 */
@Entity
@Table(name = "agentrt_job_log", indexes = {
        @Index(name = "idx_job_log_created_at", columnList = "created_at"),
        @Index(name = "idx_job_log_service_level", columnList = "service, level")
})
public class JobLog {
    @Id
    @Column(columnDefinition = "TEXT")
    private String id;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String service;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String level;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String message;

    @Column(columnDefinition = "TEXT")
    private String extra;

    @Column(name = "todo_id", columnDefinition = "TEXT")
    private String todoId;

    @Column(name = "job_key", columnDefinition = "TEXT")
    private String jobKey;

    @Column(name = "created_at", nullable = false, columnDefinition = "CHAR(19)")
    private Long createdAt;

    public JobLog() { }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getService() { return service; }
    public void setService(String service) { this.service = service; }
    public String getLevel() { return level; }
    public void setLevel(String level) { this.level = level; }
    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }
    public String getExtra() { return extra; }
    public void setExtra(String extra) { this.extra = extra; }
    public String getTodoId() { return todoId; }
    public void setTodoId(String todoId) { this.todoId = todoId; }
    public String getJobKey() { return jobKey; }
    public void setJobKey(String jobKey) { this.jobKey = jobKey; }
    public Long getCreatedAt() { return createdAt; }
    public void setCreatedAt(Long createdAt) { this.createdAt = createdAt; }
}
