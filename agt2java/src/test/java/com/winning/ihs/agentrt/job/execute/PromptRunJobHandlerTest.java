package com.winning.ihs.agentrt.job.execute;

import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.base.model.JobTodo;
import com.winning.ihs.agentrt.asset.agent.AgentService;
import com.winning.ihs.agentrt.job.execute.ExecutionContext;
import com.winning.ihs.agentrt.job.execute.HeadlessPromptRunner;
import com.winning.ihs.agentrt.job.execute.JobResult;
import com.winning.ihs.agentrt.job.execute.PromptRunJobHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PromptRunJobHandlerTest {

    @Mock DialogJobPromptRunner dialogJobPromptRunner;

    private PromptRunJobHandler handler;

    @BeforeEach
    void setUp() {
        new AgentService();
        handler = new PromptRunJobHandler(new HeadlessPromptRunner(dialogJobPromptRunner));
    }

    @Test
    void rejectsUnknownAgent() {
        JobDef def = new JobDef();
        def.setParamsJson("{\"agent\":\"missing\",\"prompt\":\"hi\"}");
        JobTodo todo = new JobTodo();
        todo.setId("job_abc123");
        when(dialogJobPromptRunner.run(any(), eq("missing"), eq("hi")))
                .thenReturn(JobResult.fail("Unknown agent: missing"));
        JobResult result = handler.execute(new ExecutionContext(todo, def, "local-test"));
        assertThat(result.status()).isEqualTo(JobResult.Status.FAIL);
        assertThat(result.errorMessage()).contains("Unknown agent");
    }

    @Test
    void usesSesJobPrefix() {
        JobDef def = new JobDef();
        def.setParamsJson("{\"agent\":\"coordinator\",\"prompt\":\"scan orders\"}");
        JobTodo todo = new JobTodo();
        todo.setId("job_abc123def456");
        String sessionId = HeadlessPromptRunner.jobSessionId(todo.getId());
        assertThat(sessionId).startsWith("ses_job_");
    }
}
