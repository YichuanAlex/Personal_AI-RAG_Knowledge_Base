package com.winning.ihs.agentrt.core.digitalspace;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class DigitalSpaceSyncServiceTest {

    @TempDir
    Path tempDir;

    private String originalRootDir;
    private String originalRepoRoot;
    private String originalMode;
    private boolean originalGitEnabled;
    private String originalAgentsUrl;

    @BeforeEach
    void setUp() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        originalRootDir = props.getRootDir();
        originalRepoRoot = props.getDigitalSpace().getRepoRoot();
        originalMode = props.getDeployment().getMode();
        originalGitEnabled = props.getDigitalSpace().getSync().isGitEnabled();
        originalAgentsUrl = props.getDigitalSpace().getAgents().getUrl();

        props.setRootDir(tempDir.toString());
        props.getDeployment().setMode("standalone");
        props.getDigitalSpace().setRepoRoot("dspace");
        props.getDigitalSpace().getAgents().setEnabled(true);
        props.getDigitalSpace().getAgents().setUrl("http://example.invalid/agents.git");
        props.getDigitalSpace().getAgents().setLocal("agents");
    }

    @AfterEach
    void tearDown() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(originalRootDir);
        props.getDigitalSpace().setRepoRoot(originalRepoRoot);
        props.getDeployment().setMode(originalMode);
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
