package com.winning.ihs.agentrt.job.execute;

import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.project.InstanceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class JobExecutionContextBinderTest {

    private static final String CHAT_ROOT = "/tmp/agent_bundle";
    private static final String AGENT_ROOT = "/tmp/dspace/agents/coordinator";

    @AfterEach
    void tearDown() {
        InstanceContext.clear();
        RequestCtx.clear();
    }

    @Test
    void prefersJobParamsWorkspaceOverDefScope() {
        JobDef def = new JobDef();
        def.setScope("workspace:" + AGENT_ROOT);
        def.setParamsJson("{\"workspace\":\"" + CHAT_ROOT + "\",\"agent\":\"composer\"}");
        assertThat(JobExecutionContextBinder.resolveWorkspaceDirectory(def, "composer"))
                .isEqualTo(CHAT_ROOT);
    }

    @Test
    void fallsBackToDefScopeWhenJobHasNoWorkspaceParam() {
        JobDef def = new JobDef();
        def.setScope("workspace:" + CHAT_ROOT);
        assertThat(JobExecutionContextBinder.resolveWorkspaceDirectory(def, null))
                .isEqualTo(CHAT_ROOT);
    }

    @Test
    void runWithContextCapturesJobWorkspaceAsSessionDirectory() {
        JobDef def = new JobDef();
        def.setParamsJson("{\"workspace\":\"" + CHAT_ROOT + "\"}");
        String result = JobExecutionContextBinder.runWithContext(def, null, "ses_job_test", () -> {
            assertThat(RequestCtx.sessionDirectory()).isEqualTo(CHAT_ROOT);
            assertThat(InstanceContext.get()).isEqualTo(CHAT_ROOT);
            return "ok";
        });
        assertThat(result).isEqualTo("ok");
        assertThat(RequestCtx.getCurrent()).isNull();
    }
}
