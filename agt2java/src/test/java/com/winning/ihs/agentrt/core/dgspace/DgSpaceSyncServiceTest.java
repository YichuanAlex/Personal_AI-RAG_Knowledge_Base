package com.winning.ihs.agentrt.core.dgspace;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.StoreConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class DgSpaceSyncServiceTest {

    @TempDir
    Path tempDir;

    private String originalRootDir;
    private String originalRepoRoot;
    private StoreConfig.Mode originalStoreMode;
    private boolean originalGitEnabled;
    private String originalAgentsUrl;

    @BeforeEach
    void setUp() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        originalRootDir = props.getRootDir();
        originalRepoRoot = props.getDgSpace().getRepoRoot();
        originalStoreMode = props.getStore().getMode();
        originalGitEnabled = props.getDgSpace().getSync().isGitEnabled();
        originalAgentsUrl = props.getDgSpace().getAgents().getUrl();

        props.setRootDir(tempDir.toString());
        props.getStore().setMode("disk");
        props.getDgSpace().setRepoRoot("dspace");
        props.getDgSpace().getAgents().setEnabled(true);
        props.getDgSpace().getAgents().setUrl("http://example.invalid/agents.git");
        props.getDgSpace().getAgents().setLocal("agents");
    }

    @AfterEach
    void tearDown() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(originalRootDir);
        props.getDgSpace().setRepoRoot(originalRepoRoot);
        props.getStore().setMode(originalStoreMode == StoreConfig.Mode.DB ? "db" : "disk");
        props.getDgSpace().getSync().setGitEnabled(originalGitEnabled);
        props.getDgSpace().getAgents().setUrl(originalAgentsUrl);
    }

    @Test
    void ensureRepo_skipsCloneWhenGitDisabled() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.getDgSpace().getSync().setGitEnabled(false);

        Path local = DgSpaceSyncService.ensureRepo(props, DgSpaceRepoType.AGENTS, null);

        assertThat(local).isEqualTo(tempDir.resolve("dspace/agents").toAbsolutePath().normalize());
        assertThat(Files.exists(local.getParent())).isTrue();
        assertThat(DgSpaceSyncService.isGitRepo(local)).isFalse();
    }

    @Test
    void pullRepo_noopsWhenGitDisabled() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.getDgSpace().getSync().setGitEnabled(false);

        boolean changed = DgSpaceSyncService.pullRepo(props, DgSpaceRepoType.AGENTS, null);

        assertThat(changed).isFalse();
    }
}
