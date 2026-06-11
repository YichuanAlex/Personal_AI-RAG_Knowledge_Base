package com.winning.ihs.agentrt.job.instance;

import com.winning.ihs.agentrt.base.mapper.JobInstanceMapper;
import com.winning.ihs.agentrt.base.model.JobInstance;
import com.winning.ihs.agentrt.job.config.JobProperties;
import com.winning.ihs.agentrt.job.recovery.JobOrphanRecovery;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class InstanceHeartbeat {

    private final JobInstanceMapper instanceMapper;
    private final JobProperties properties;
    private final JobOrphanRecovery orphanRecovery;

    @Value("${server.port:5700}")
    private int serverPort;

    public InstanceHeartbeat(JobInstanceMapper instanceMapper, JobProperties properties,
                           JobOrphanRecovery orphanRecovery) {
        this.instanceMapper = instanceMapper;
        this.properties = properties;
        this.orphanRecovery = orphanRecovery;
    }

    public void tick() {
        long now = System.currentTimeMillis();
        JobInstance row = new JobInstance();
        row.setInstanceId(properties.getInstanceId());
        row.setHost("localhost");
        row.setPort(serverPort);
        row.setVersion("agentrt");
        row.setActiveJobs(0);
        row.setActiveSessions(0);
        row.setLoadPct(0);
        row.setStatus("ONLINE");
        row.setLeaseUntil(now + properties.getInstance().getHeartbeatIntervalMs() * 2L);
        row.setUpdatedAt(now);
        instanceMapper.upsertHeartbeat(row);
        instanceMapper.markOfflineStale(now, now);
        orphanRecovery.recover(now);
    }
}
