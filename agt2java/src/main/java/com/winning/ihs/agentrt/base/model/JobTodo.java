package com.winning.ihs.agentrt.base.model;

import com.winning.ihs.agentrt.base.convert.Char19TimestampConverter;
import jakarta.persistence.*;

/**
 * 任务实例 — agentrt_job_todo。
 */
@Entity
@Table(name = "agentrt_job_todo", indexes = {
        @Index(name = "idx_job_todo_claim", columnList = "status, fire_at"),
        @Index(name = "idx_job_todo_job_key", columnList = "job_key, fire_at"),
        @Index(name = "idx_job_todo_executor", columnList = "executor_id, status")
}, uniqueConstraints = {
        @UniqueConstraint(name = "uq_job_todo_key_fire", columnNames = {"job_key", "fire_at"})
})
public class JobTodo {

    @Id
    @Column(nullable = false, length = 32)
    private String id;

    @Column(name = "job_key", nullable = false, length = 128)
    private String jobKey;

    @Convert(converter = Char19TimestampConverter.class)
    @Column(name = "fire_at", nullable = false, columnDefinition = "CHAR(19)")
    private long fireAt;

    @Column(nullable = false, length = 16)
    private String status;

    @Column(name = "trigger_mode", nullable = false, length = 16)
    private String triggerMode;

    @Column(name = "executor_id", length = 128)
    private String executorId;

    @Convert(converter = Char19TimestampConverter.class)
    @Column(name = "claimed_at", columnDefinition = "CHAR(19)")
    private Long claimedAt;

    @Convert(converter = Char19TimestampConverter.class)
    @Column(name = "started_at", columnDefinition = "CHAR(19)")
    private Long startedAt;

    @Convert(converter = Char19TimestampConverter.class)
    @Column(name = "finished_at", columnDefinition = "CHAR(19)")
    private Long finishedAt;

    @Column(name = "duration_ms")
    private Long durationMs;

    @Column(nullable = false)
    private int attempt;

    @Column(name = "shard_index", nullable = false)
    private int shardIndex;

    @Column(name = "shard_total", nullable = false)
    private int shardTotal;

    @Column(name = "params_snapshot", columnDefinition = "TEXT")
    private String paramsSnapshot;

    @Column(name = "result_summary", columnDefinition = "TEXT")
    private String resultSummary;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "token_json", columnDefinition = "TEXT")
    private String tokenJson;

    @Column(name = "parent_todo_id", length = 32)
    private String parentTodoId;

    @Convert(converter = Char19TimestampConverter.class)
    @Column(name = "created_at", nullable = false, columnDefinition = "CHAR(19)")
    private long createdAt;

    public JobTodo() { }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getJobKey() { return jobKey; }
    public void setJobKey(String jobKey) { this.jobKey = jobKey; }
    public long getFireAt() { return fireAt; }
    public void setFireAt(long fireAt) { this.fireAt = fireAt; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getTriggerMode() { return triggerMode; }
    public void setTriggerMode(String triggerMode) { this.triggerMode = triggerMode; }
    public String getExecutorId() { return executorId; }
    public void setExecutorId(String executorId) { this.executorId = executorId; }
    public Long getClaimedAt() { return claimedAt; }
    public void setClaimedAt(Long claimedAt) { this.claimedAt = claimedAt; }
    public Long getStartedAt() { return startedAt; }
    public void setStartedAt(Long startedAt) { this.startedAt = startedAt; }
    public Long getFinishedAt() { return finishedAt; }
    public void setFinishedAt(Long finishedAt) { this.finishedAt = finishedAt; }
    public Long getDurationMs() { return durationMs; }
    public void setDurationMs(Long durationMs) { this.durationMs = durationMs; }
    public int getAttempt() { return attempt; }
    public void setAttempt(int attempt) { this.attempt = attempt; }
    public int getShardIndex() { return shardIndex; }
    public void setShardIndex(int shardIndex) { this.shardIndex = shardIndex; }
    public int getShardTotal() { return shardTotal; }
    public void setShardTotal(int shardTotal) { this.shardTotal = shardTotal; }
    public String getParamsSnapshot() { return paramsSnapshot; }
    public void setParamsSnapshot(String paramsSnapshot) { this.paramsSnapshot = paramsSnapshot; }
    public String getResultSummary() { return resultSummary; }
    public void setResultSummary(String resultSummary) { this.resultSummary = resultSummary; }
    public String getErrorMessage() { return errorMessage; }
    public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }
    public String getTokenJson() { return tokenJson; }
    public void setTokenJson(String tokenJson) { this.tokenJson = tokenJson; }
    public String getParentTodoId() { return parentTodoId; }
    public void setParentTodoId(String parentTodoId) { this.parentTodoId = parentTodoId; }
    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }
}
