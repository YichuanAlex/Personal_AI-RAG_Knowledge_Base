package com.winning.ihs.agentrt.core.shedule;

import com.winning.ihs.agentrt.asset.bundle.BundleAssets;
import com.winning.ihs.agentrt.asset.bundle.BundleRef;
import com.winning.ihs.agentrt.asset.bundle.RuntimeAssetsLoader;
import com.winning.ihs.agentrt.asset.dgspace.DgspaceService;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class BundlePullSchedulerTest {

    @TempDir
    Path tempDir;

    private DgspaceService previousInstance;

    @BeforeEach
    void setUp() {
        previousInstance = DgspaceService.INSTANCE;
    }

    @AfterEach
    void tearDown() {
        DgspaceService.INSTANCE = previousInstance;
        RuntimeAssetsLoader.invalidateAll();
    }

    @Test
    void pullDgSpaceReposSkipsReloadWhenGitSyncDisabled() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(tempDir.toString());
        props.getDgSpace().setRepoRoot(tempDir.resolve("dgspace").toString());
        props.getDgSpace().getSystem().setLocal("system");
        props.getDgSpace().getAgents().setLocal("agents");
        props.getDgSpace().getDoppel().setLocal("doppel");
        props.getDgSpace().getGroups().setLocal("groups");
        props.getDgSpace().getSync().setGitEnabled(false);

        Path repo = tempDir.resolve("dgspace");
        Files.createDirectories(repo.resolve("system/skills"));

        DgspaceService svc = DgspaceService.view(props);
        assertThat(svc).isNotNull();
        DgspaceService.INSTANCE = svc;

        List<BundleRef> roots = List.of(new BundleRef(repo.resolve("system"), 0, "system"));
        BundleAssets cached = RuntimeAssetsLoader.loadMerged(roots);

        BundlePullScheduler.pullDgSpaceRepos(props);

        assertThat(RuntimeAssetsLoader.loadMerged(roots)).isSameAs(cached);
    }
}
