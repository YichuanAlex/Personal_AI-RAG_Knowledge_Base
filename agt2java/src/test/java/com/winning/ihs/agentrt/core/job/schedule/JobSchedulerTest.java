package com.winning.ihs.agentrt.core.job.schedule;

import com.winning.ihs.agentrt.core.job.config.JobProperties;
import com.winning.ihs.agentrt.core.job.instance.InstanceHeartbeat;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class JobSchedulerTest {

    @Mock LeaderElection leaderElection;
    @Mock TodoGenerator todoGenerator;
    @Mock InstanceHeartbeat instanceHeartbeat;

    JobScheduler scheduler;

    @BeforeEach
    void setUp() {
        JobProperties p = new JobProperties();
        p.setInstanceId("n1");
        scheduler = new JobScheduler(p, leaderElection, todoGenerator, instanceHeartbeat);
    }

    @Test
    void nonLeaderDoesNotCallGenerator() {
        when(leaderElection.tryAcquire("n1")).thenReturn(false);
        scheduler.scheduleTick();
        verify(todoGenerator, never()).generateDueTodos(anyLong());
    }

    @Test
    void leaderCallsGeneratorOncePerTick() {
        when(leaderElection.tryAcquire("n1")).thenReturn(true);
        scheduler.scheduleTick();
        verify(todoGenerator).generateDueTodos(anyLong());
        verify(leaderElection).renew("n1");
    }
}
