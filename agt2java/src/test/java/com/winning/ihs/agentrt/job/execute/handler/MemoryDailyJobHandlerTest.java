package com.winning.ihs.agentrt.job.execute.handler;

import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.base.model.JobTodo;
import com.winning.ihs.agentrt.base.service.JobService;
import com.winning.ihs.agentrt.job.execute.ExecutionContext;
import com.winning.ihs.agentrt.job.execute.JobResult;
import com.winning.ihs.agentrt.job.execute.MemoryDailyJobHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class MemoryDailyJobHandlerTest {

    @AfterEach
    void clear() {
        JobService.INSTANCE = null;
    }

    @Test
    void delegatesToJobServiceRunDaily() {
        JobService svc = mock(JobService.class);
        JobService.INSTANCE = svc;
        MemoryDailyJobHandler handler = new MemoryDailyJobHandler();
        JobTodo todo = new JobTodo();
        todo.setId("job_x");
        JobDef def = new JobDef();
        JobResult result = handler.execute(new ExecutionContext(todo, def, "test"));
        verify(svc, times(1)).runDaily();
        assertThat(result.status()).isEqualTo(JobResult.Status.SUCCESS);
    }
}
