package com.winning.ihs.agentrt.base.service;

import com.winning.ihs.agentrt.asset.agent.Agent;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.agent.AgentService;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@Disabled("MemoryToolSupport类路径问题")
class AgentServiceDgSpaceScanTest {

    @TempDir
    Path tempDir;

    private AgentService service;
    private String originalRepoRoot;
    private String originalAgentsUrl;

    @BeforeEach
    void setUp() {
        service = new AgentService();
        AgentRTProp props = AgentRTProp.INSTANCE;
        originalRepoRoot = props.getDgSpace().getRepoRoot();
        originalAgentsUrl = props.getDgSpace().getAgents().getUrl();
    }

    @AfterEach
    void restore() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.getDgSpace().setRepoRoot(originalRepoRoot);
        props.getDgSpace().getAgents().setUrl(originalAgentsUrl);
        service.getAgentRegistry().clear();
    }

    @Test
    void scanRegistersMdtmsAndEmrqcSeparately() throws Exception {
        Path agentsRoot = tempDir.resolve("dspace/agents");
        for (var spec : List.of(
                new String[] {"mdtms", "MDT智能体"},
                new String[] {"emrqc", "病历质控"})) {
            Path dir = agentsRoot.resolve(spec[0]).resolve(".agent");
            Files.createDirectories(dir);
            Files.writeString(dir.resolve("agent.md"), """
                    ---
                    name: %s
                    display_name: %s
                    mode: primary
                    ---
                    prompt
                    """.formatted(spec[0], spec[1]));
        }

        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(tempDir.toString());
        props.getDgSpace().setRepoRoot("dspace");
        props.getDgSpace().getAgents().setLocal("agents");
        props.getDgSpace().getAgents().setEnabled(true);
        props.getDgSpace().getAgents().setUrl("http://example.invalid/agents.git");

        service.getAgentRegistry().clear();
        List<Agent> agents = service.listAgents();

        assertThat(agents.stream().map(a -> a.info().getName())).contains("mdtms", "emrqc");
        assertThat(service.getAgent("mdtms").info().getDisplayName()).isEqualTo("MDT智能体");
        assertThat(service.getAgent("emrqc").info().getDisplayName()).isEqualTo("病历质控");
    }
}
