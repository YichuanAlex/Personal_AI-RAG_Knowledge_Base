package com.winning.ihs.agentrt.job.recovery;

import com.winning.ihs.agentrt.base.mapper.JobDefMapper;
import com.winning.ihs.agentrt.base.mapper.JobTodoMapper;
import com.winning.ihs.agentrt.base.model.JobTodo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JobOrphanRecoveryTest {

    @Mock JobTodoMapper todoMapper;
    @Mock JobDefMapper defMapper;

    @InjectMocks
    JobOrphanRecovery recovery;

    @Test
    void recoversOrphanRunningToPending() {
        JobTodo orphan = new JobTodo();
        orphan.setId("job_orphan1");
        orphan.setJobKey("dialog:workspace:test:job1");
        orphan.setExecutorId("dead-instance");
        when(todoMapper.listOrphanRunning(1_000L)).thenReturn(List.of(orphan));
        when(todoMapper.recoverOrphanToPending(eq("job_orphan1"), eq(1_000L), eq(JobOrphanRecovery.RECOVER_MSG)))
                .thenReturn(1);

        assertThat(recovery.recover(1_000L)).isEqualTo(1);
        verify(todoMapper).recoverOrphanToPending("job_orphan1", 1_000L, JobOrphanRecovery.RECOVER_MSG);
    }

    @Test
    void noOpWhenNoOrphans() {
        when(todoMapper.listOrphanRunning(2_000L)).thenReturn(List.of());
        assertThat(recovery.recover(2_000L)).isZero();
    }
}
