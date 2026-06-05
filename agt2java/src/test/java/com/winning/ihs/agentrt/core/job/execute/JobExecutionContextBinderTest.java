package com.winning.ihs.agentrt.core.job.execute;

import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.base.service.AgentService;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.project.InstanceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class JobExecutionContextBinderTest {

    private static final String AGENT_ROOT = "/tmp/dspace/agents/coordinator";
    private static final String CHAT_ROOT = "/tmp/agent_bundle";

    @BeforeEach
    void setUp() {
        AgentService svc = new AgentService();
        AgentInfo coordinator = AgentInfo.builder().name("coordinator").build();
        Map<String, Object> opts = new LinkedHashMap<>();
        opts.put("workspace_root", AGENT_ROOT);
        opts.put("digital_space_agent_id", "coordinator");
        coordinator.setOptions(opts);
        svc.getAgentRegistry().put("coordinator", coordinator);
    }

    @AfterEach
    void tearDown() {
        InstanceContext.clear();
        RequestCtx.clear();
    }

    @Test
    void prefersAgentWorkspaceOverDefScope() {
        JobDef def = new JobDef();
        def.setScope("workspace:" + CHAT_ROOT);
        assertThat(JobExecutionContextBinder.resolveWorkspaceDirectory(def, "coordinator"))
                .isEqualTo(AGENT_ROOT);
    }

    @Test
    void bindsRequestCtxAndInstanceForJobThread() {
        JobDef def = new JobDef();
        def.setScope("workspace:" + CHAT_ROOT);
        String result = JobExecutionContextBinder.runWithContext(def, "coordinator", "ses_job_test", () -> {
            assertThat(InstanceContext.get()).isEqualTo(AGENT_ROOT);
            assertThat(RequestCtx.getCurrent()).isNotNull();
            assertThat(RequestCtx.currentMaterialsRoot()).isNotNull();
            assertThat(RequestCtx.currentMaterialsRoot().toString()).contains("coordinator");
            return "ok";
        });
        assertThat(result).isEqualTo("ok");
        assertThat(RequestCtx.getCurrent()).isNull();
    }
}
