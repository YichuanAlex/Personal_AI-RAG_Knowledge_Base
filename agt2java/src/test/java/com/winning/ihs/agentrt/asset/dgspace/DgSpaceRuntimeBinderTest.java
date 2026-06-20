package com.winning.ihs.agentrt.asset.dgspace;

import com.winning.ihs.agentrt.asset.dgspace.DgspaceService;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.memory.MemoryWorkspaceScope;
import com.winning.ihs.agentrt.core.project.Instance;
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

class DgSpaceRuntimeBinderTest {

    @TempDir
    Path repoRoot;

    private String originalRootDir;
    private String originalRepoRoot;

    @BeforeEach
    void setUp() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        originalRootDir = props.getRootDir();
        originalRepoRoot = props.getDgSpace().getRepoRoot();
        props.setRootDir(repoRoot.toString());
        props.getDgSpace().setRepoRoot("dspace");
        props.getDgSpace().getAgents().setEnabled(true);
        RequestCtx.setCurrent("s1", "u1", null);
    }

    @AfterEach
    void tearDown() {
        RequestCtx.clear();
        InstanceContext.clear();
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(originalRootDir);
        props.getDgSpace().setRepoRoot(originalRepoRoot);
    }

    @Test
    void bindsApplicationAgentWorkspaceOverSessionDirectory() throws Exception {
        Path wspace = repoRoot.resolve("dspace/wspace");
        Path agentDir = repoRoot.resolve("dspace/agents/mdtms");
        Files.createDirectories(wspace);
        Files.createDirectories(agentDir);

        InstanceContext.set(wspace.toString());
        RequestCtx.captureSessionDirectory();

        Map<String, Object> opts = new LinkedHashMap<>();
        opts.put("workspace_root", agentDir.toString());
        opts.put(MemoryWorkspaceScope.OPTION_DGSPACE_AGENT_ID, "mdtms");
        AgentInfo mdtms = AgentInfo.builder().name("mdtms").options(opts).build();

        DgspaceService.bindForAgent(mdtms);

        assertThat(Instance.directory()).isEqualTo(agentDir.toAbsolutePath().normalize().toString());
        assertThat(RequestCtx.sessionDirectory()).isEqualTo(wspace.toAbsolutePath().normalize().toString());
        assertThat(RequestCtx.currentMaterialsRoot()).isEqualTo(agentDir.toAbsolutePath().normalize());
    }

    @Test
    void restoresSessionDirectoryWhenDigitalSpaceUnbound() throws Exception {
        Path wspace = repoRoot.resolve("dspace/wspace");
        Files.createDirectories(wspace);
        InstanceContext.set(wspace.toString());
        RequestCtx.captureSessionDirectory();

        DgspaceService.bindForAgent(null);

        assertThat(Instance.directory()).isEqualTo(wspace.toAbsolutePath().normalize().toString());
        assertThat(RequestCtx.currentDgSpaceRef()).isNull();
    }
}
