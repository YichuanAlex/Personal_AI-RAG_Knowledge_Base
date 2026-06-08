package com.winning.ihs.agentrt.job.execute;

import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.base.service.AgentService;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.memory.MemoryWorkspaceScope;
import com.winning.ihs.agentrt.core.project.InstanceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class JobExecutionContextBinderTest {

    @TempDir
    Path tempDir;

    private static final String CHAT_ROOT = "/tmp/agent_bundle";

    private String originalRootDir;
    private String originalAgentsUrl;
    private String originalSystemUrl;
    private Path agentDir;

    @BeforeEach
    void setUp() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        originalRootDir = props.getRootDir();
        originalAgentsUrl = props.getDgSpace().getAgents().getUrl();
        originalSystemUrl = props.getDgSpace().getSystem().getUrl();

        props.setRootDir(tempDir.toString());
        props.getDgSpace().setRepoRoot("dspace");
        props.getDgSpace().getAgents().setEnabled(true);
        props.getDgSpace().getAgents().setUrl("file:///test-agents");
        props.getDgSpace().getSystem().setUrl("file:///test-system");

        agentDir = tempDir.resolve("dspace/agents/coordinator");
        Files.createDirectories(agentDir);

        if (AgentService.INSTANCE == null) {
            new AgentService();
        }
        Map<String, Object> opts = new LinkedHashMap<>();
        opts.put("workspace_root", agentDir.toString());
        opts.put(MemoryWorkspaceScope.OPTION_DGSPACE_AGENT_ID, "coordinator");
        AgentInfo coordinator = AgentInfo.builder().name("coordinator").options(opts).build();
        AgentService.INSTANCE.getAgentRegistry().put("coordinator", coordinator);
    }

    @AfterEach
    void tearDown() {
        InstanceContext.clear();
        RequestCtx.clear();
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(originalRootDir);
        props.getDgSpace().getAgents().setUrl(originalAgentsUrl);
        props.getDgSpace().getSystem().setUrl(originalSystemUrl);
    }

    @Test
    void prefersAgentWorkspaceOverDefScope() {
        JobDef def = new JobDef();
        def.setScope("workspace:" + CHAT_ROOT);
        assertThat(JobExecutionContextBinder.resolveWorkspaceDirectory(def, "coordinator"))
                .isEqualTo(agentDir.toAbsolutePath().normalize().toString());
    }

    @Test
    void bindsRequestCtxAndInstanceForJobThread() {
        JobDef def = new JobDef();
        def.setScope("workspace:" + CHAT_ROOT);
        String result = JobExecutionContextBinder.runWithContext(def, "coordinator", "ses_job_test", () -> {
            assertThat(InstanceContext.get()).isEqualTo(agentDir.toAbsolutePath().normalize().toString());
            assertThat(RequestCtx.getCurrent()).isNotNull();
            assertThat(RequestCtx.currentMaterialsRoot()).isNotNull();
            assertThat(RequestCtx.currentMaterialsRoot().toString()).contains("coordinator");
            return "ok";
        });
        assertThat(result).isEqualTo("ok");
        assertThat(RequestCtx.getCurrent()).isNull();
    }
}
