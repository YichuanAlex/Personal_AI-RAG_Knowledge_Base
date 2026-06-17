package com.winning.ihs.agentrt.base.model;

import com.winning.ihs.agentrt.base.convert.Char19TimestampConverter;
import jakarta.persistence.*;

/**
 * 调度 leader 租约 — agentrt_job_leader。
 */
@Entity
@Table(name = "agentrt_job_leader")
public class JobLeader {

    @Id
    @Column(name = "lock_key", nullable = false, length = 64)
    private String lockKey;

    @Column(name = "holder_id", length = 128)
    private String holderId;

    @Convert(converter = Char19TimestampConverter.class)
    @Column(name = "lease_until", nullable = false, columnDefinition = "CHAR(19)")
    private long leaseUntil;

    @Convert(converter = Char19TimestampConverter.class)
    @Column(name = "updated_at", nullable = false, columnDefinition = "CHAR(19)")
    private long updatedAt;

    public JobLeader() { }

    public String getLockKey() { return lockKey; }
    public void setLockKey(String lockKey) { this.lockKey = lockKey; }
    public String getHolderId() { return holderId; }
    public void setHolderId(String holderId) { this.holderId = holderId; }
    public long getLeaseUntil() { return leaseUntil; }
    public void setLeaseUntil(long leaseUntil) { this.leaseUntil = leaseUntil; }
    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long updatedAt) { this.updatedAt = updatedAt; }
}
