package com.winning.ihs.agentrt.base.model;

import com.winning.ihs.agentrt.base.convert.Char19TimestampConverter;
import jakarta.persistence.*;

/**
 * 同步日志模型 — 记录数据同步任务的执行情况（类型、计数、错误等）。
 */
@Entity
@Table(name = "agentrt_sync_log", indexes = {
        @Index(name = "idx_sync_log_type_started", columnList = "sync_type, started_at DESC")
})
public class SyncLog {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "sync_type", nullable = false, columnDefinition = "TEXT")
    private String syncType;

    @Column(name = "total_count")
    private Integer totalCount;

    @Column(name = "add_count")
    private Integer addCount;

    @Column(name = "update_count")
    private Integer updateCount;

    @Column(name = "lock_count")
    private Integer lockCount;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Convert(converter = Char19TimestampConverter.class)
    @Column(name = "started_at", nullable = false, columnDefinition = "CHAR(19)")
    private Long startedAt;

    @Convert(converter = Char19TimestampConverter.class)
    @Column(name = "finished_at", columnDefinition = "CHAR(19)")
    private Long finishedAt;

    public SyncLog() { }

    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }
    public String getSyncType() { return syncType; }
    public void setSyncType(String syncType) { this.syncType = syncType; }
    public Integer getTotalCount() { return totalCount; }
    public void setTotalCount(Integer totalCount) { this.totalCount = totalCount; }
    public Integer getAddCount() { return addCount; }
    public void setAddCount(Integer addCount) { this.addCount = addCount; }
    public Integer getUpdateCount() { return updateCount; }
    public void setUpdateCount(Integer updateCount) { this.updateCount = updateCount; }
    public Integer getLockCount() { return lockCount; }
    public void setLockCount(Integer lockCount) { this.lockCount = lockCount; }
    public String getErrorMessage() { return errorMessage; }
    public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }
    public Long getStartedAt() { return startedAt; }
    public void setStartedAt(Long startedAt) { this.startedAt = startedAt; }
    public Long getFinishedAt() { return finishedAt; }
    public void setFinishedAt(Long finishedAt) { this.finishedAt = finishedAt; }
}
