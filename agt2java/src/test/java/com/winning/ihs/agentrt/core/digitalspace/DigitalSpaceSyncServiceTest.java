package com.winning.ihs.agentrt.core.digitalspace;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class DigitalSpaceSyncServiceTest {

    @TempDir
    Path tempDir;

    private String originalRootDir;
    private String originalRepoRoot;
    private Map<String, Object> originalStandalone;
    private boolean originalGitEnabled;
    private String originalAgentsUrl;

    @BeforeEach
    void setUp() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        originalRootDir = props.getDeployment().getRootDir();
        originalRepoRoot = props.getDigitalSpace().getRepoRoot();
        originalStandalone = props.getDeployment().getStandalone();
        originalGitEnabled = props.getDigitalSpace().getSync().isGitEnabled();
        originalAgentsUrl = props.getDigitalSpace().getAgents().getUrl();

        props.getDeployment().setRootDir(tempDir.toString());
        props.getDeployment().setStandalone(Map.of());
        props.getDigitalSpace().setRepoRoot("dspace");
        props.getDigitalSpace().getAgents().setEnabled(true);
        props.getDigitalSpace().getAgents().setUrl("http://example.invalid/agents.git");
        props.getDigitalSpace().getAgents().setLocal("agents");
    }

    @AfterEach
    void tearDown() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.getDeployment().setRootDir(originalRootDir);
        props.getDigitalSpace().setRepoRoot(originalRepoRoot);
        props.getDeployment().setStandalone(originalStandalone);
        props.getDigitalSpace().getSync().setGitEnabled(originalGitEnabled);
        props.getDigitalSpace().getAgents().setUrl(originalAgentsUrl);
    }

    @Test
    void ensureRepo_skipsCloneWhenGitDisabled() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.getDigitalSpace().getSync().setGitEnabled(false);

        Path local = DigitalSpaceSyncService.ensureRepo(props, DigitalSpaceRepoType.AGENTS, null);

        assertThat(local).isEqualTo(tempDir.resolve("dspace/agents").toAbsolutePath().normalize());
        assertThat(Files.exists(local.getParent())).isTrue();
        assertThat(DigitalSpaceSyncService.isGitRepo(local)).isFalse();
    }

    @Test
    void pullRepo_noopsWhenGitDisabled() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.getDigitalSpace().getSync().setGitEnabled(false);

        boolean changed = DigitalSpaceSyncService.pullRepo(props, DigitalSpaceRepoType.AGENTS, null);

        assertThat(changed).isFalse();
    }
}
