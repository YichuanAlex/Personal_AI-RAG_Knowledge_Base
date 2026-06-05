package com.winning.ihs.agentrt.core.job.schedule;

import com.winning.ihs.agentrt.base.mapper.JobLeaderMapper;
import com.winning.ihs.agentrt.base.model.JobLeader;
import com.winning.ihs.agentrt.core.job.config.JobProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LeaderElectionTest {

    @Mock JobLeaderMapper leaderMapper;
    JobProperties properties;
    LeaderElection election;

    @BeforeEach
    void setUp() {
        properties = new JobProperties();
        properties.getScheduler().setLeaderLeaseMs(15_000);
        election = new LeaderElection(leaderMapper, properties);
    }

    @Test
    void acquiresWhenLeaseExpired() {
        JobLeader row = new JobLeader();
        row.setLockKey(LeaderElection.GLOBAL_LOCK);
        row.setHolderId("other");
        row.setLeaseUntil(System.currentTimeMillis() - 1000);
        when(leaderMapper.selectForUpdate(LeaderElection.GLOBAL_LOCK)).thenReturn(row);

        assertThat(election.tryAcquire("node-a")).isTrue();
        verify(leaderMapper).updateLease(eq(LeaderElection.GLOBAL_LOCK), eq("node-a"), anyLong(), anyLong());
    }

    @Test
    void failsWhenOtherHoldsValidLease() {
        JobLeader row = new JobLeader();
        row.setHolderId("other");
        row.setLeaseUntil(System.currentTimeMillis() + 60_000);
        when(leaderMapper.selectForUpdate(LeaderElection.GLOBAL_LOCK)).thenReturn(row);

        assertThat(election.tryAcquire("node-a")).isFalse();
        verify(leaderMapper, never()).updateLease(any(), any(), anyLong(), anyLong());
    }

    @Test
    void renewsWhenAlreadyHolder() {
        JobLeader row = new JobLeader();
        row.setHolderId("node-a");
        row.setLeaseUntil(System.currentTimeMillis() + 60_000);
        when(leaderMapper.selectForUpdate(LeaderElection.GLOBAL_LOCK)).thenReturn(row);

        election.renew("node-a");
        verify(leaderMapper).updateLease(eq(LeaderElection.GLOBAL_LOCK), eq("node-a"), anyLong(), anyLong());
    }
}
