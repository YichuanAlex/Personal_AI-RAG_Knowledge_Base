package com.winning.ihs.agentrt.core.job.schedule;

import com.winning.ihs.agentrt.base.mapper.JobLeaderMapper;
import com.winning.ihs.agentrt.base.model.JobLeader;
import com.winning.ihs.agentrt.base.utils.AgentRtTime;
import com.winning.ihs.agentrt.core.job.config.JobProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class LeaderElection {

    public static final String GLOBAL_LOCK = "scheduler:global";
    private static final Logger log = LoggerFactory.getLogger(LeaderElection.class);

    private final JobLeaderMapper leaderMapper;
    private final JobProperties properties;

    public LeaderElection(JobLeaderMapper leaderMapper, JobProperties properties) {
        this.leaderMapper = leaderMapper;
        this.properties = properties;
    }

    @Transactional
    public boolean tryAcquire(String instanceId) {
        long now = System.currentTimeMillis();
        JobLeader row = leaderMapper.selectForUpdate(GLOBAL_LOCK);
        if (row == null) {
            row = bootstrapLeaderRow();
            if (row == null) {
                return false;
            }
        }
        long leaseUntil = row.getLeaseUntil();
        String holder = row.getHolderId();
        if (holder == null || holder.isBlank() || leaseUntil < now || instanceId.equals(holder)) {
            long newLease = now + properties.getScheduler().getLeaderLeaseMs();
            leaderMapper.updateLease(GLOBAL_LOCK, instanceId, newLease, now);
            return true;
        }
        return false;
    }

    @Transactional
    public void renew(String instanceId) {
        long now = System.currentTimeMillis();
        JobLeader row = leaderMapper.selectForUpdate(GLOBAL_LOCK);
        if (row != null && instanceId.equals(row.getHolderId())) {
            leaderMapper.updateLease(GLOBAL_LOCK, instanceId, now + properties.getScheduler().getLeaderLeaseMs(), now);
        }
    }

    /** 库表缺 seed 时自愈（常见于 JPA 建表未跑迁移脚本）。 */
    private JobLeader bootstrapLeaderRow() {
        Long epoch = AgentRtTime.parse("1970-01-01 08:00:00");
        long seedTs = epoch != null ? epoch : 0L;
        try {
            leaderMapper.insertSeed(GLOBAL_LOCK, seedTs, seedTs);
            log.warn("agentrt_job_leader missing seed row; inserted lock_key={}", GLOBAL_LOCK);
            return leaderMapper.selectForUpdate(GLOBAL_LOCK);
        } catch (Exception e) {
            log.error("failed to bootstrap agentrt_job_leader: {}", e.getMessage());
            return null;
        }
    }
}
