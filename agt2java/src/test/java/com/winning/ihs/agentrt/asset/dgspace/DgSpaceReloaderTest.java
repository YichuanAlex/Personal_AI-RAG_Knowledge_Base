package com.winning.ihs.agentrt.asset.dgspace;

import com.winning.ihs.agentrt.asset.agent.AgentRegistry;
import com.winning.ihs.agentrt.asset.avatar.AvatarRegistry;
import com.winning.ihs.agentrt.asset.group.GroupRegistry;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class DgSpaceReloaderTest {

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        AgentRegistry.init();
    }

    @AfterEach
    void tearDown() {
        AvatarRegistry.clear();
    }

    @Test
    void reloadRebuildsSpaceAndRefreshesAvatars() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(tempDir.toString());
        props.getDgSpace().setRepoRoot(tempDir.resolve("dgspace").toString());
        props.getDgSpace().getSystem().setLocal("system");
        props.getDgSpace().getAgents().setLocal("agents");
        props.getDgSpace().getDoppel().setLocal("doppel");
        props.getDgSpace().getGroups().setLocal("groups");

        Path repo = tempDir.resolve("dgspace");
        Files.createDirectories(repo.resolve("system/skills"));
        Path coachManifest = repo.resolve("doppel/admin/coach/.agent/person/manifest.yaml");
        Files.createDirectories(coachManifest.getParent());
        Files.writeString(coachManifest, """
                name: coach
                instanceId: coach
                """);

        DgspaceService svc = DgspaceService.view(props);
        assertThat(svc).isNotNull();
        assertThat(svc.listDoppelUserIds()).contains("admin");

        svc.reload();

        assertThat(DgspaceService.view(props)).isNotNull();
        assertThat(GroupRegistry.list()).isNotNull();
        assertThat(svc.listDoppelUserIds()).contains("admin");
        assertThat(svc.scanSummary().repoPresent()).isTrue();
    }
}
