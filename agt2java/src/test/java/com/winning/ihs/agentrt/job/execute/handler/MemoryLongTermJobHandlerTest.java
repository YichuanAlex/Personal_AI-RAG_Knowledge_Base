package com.winning.ihs.agentrt.job.execute.handler;

import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.base.model.JobTodo;
import com.winning.ihs.agentrt.base.service.JobService;
import com.winning.ihs.agentrt.job.execute.ExecutionContext;
import com.winning.ihs.agentrt.job.execute.JobResult;
import com.winning.ihs.agentrt.job.execute.MemoryLongTermJobHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class MemoryLongTermJobHandlerTest {

    @AfterEach
    void clear() {
        JobService.INSTANCE = null;
    }

    @Test
    void delegatesToJobServiceRunLongTerm() {
        JobService svc = mock(JobService.class);
        JobService.INSTANCE = svc;
        MemoryLongTermJobHandler handler = new MemoryLongTermJobHandler();
        JobResult result = handler.execute(new ExecutionContext(new JobTodo(), new JobDef(), "test"));
        verify(svc, times(1)).runLongTerm();
        assertThat(result.status()).isEqualTo(JobResult.Status.SUCCESS);
    }
}
