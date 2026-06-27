package com.winning.ihs.agentic.sync;

import com.winning.ihs.agentic.config.GitDspaceSyncProperties;
import com.winning.ihs.agentic.sync.GitDspaceUserRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class GitDspaceSyncServiceTest {

    @Test
    void workspaceRootIsSiblingToRunningDir(@TempDir Path tempDir) {
        Path backendDir = tempDir.resolve("backend");
        String previous = System.getProperty("user.dir");
        try {
            System.setProperty("user.dir", backendDir.toString());
            GitDspaceSyncProperties props = new GitDspaceSyncProperties();
            props.setDir("git_dspace");
            GitDspaceSyncService svc = new GitDspaceSyncService(props);
            assertThat(svc.workspaceRoot()).isEqualTo(tempDir.resolve("git_dspace").normalize());
        } finally {
            if (previous != null) {
                System.setProperty("user.dir", previous);
            } else {
                System.clearProperty("user.dir");
            }
        }
    }

    @Test
    void resolveRemoteUrls() {
        GitDspaceSyncProperties props = new GitDspaceSyncProperties();
        props.setBaseUrl("http://172.17.1.56:3000/admin/");
        props.getAgents().setPath("agents-repo.git");
        props.getSystem().setPath("system-repo.git");
        props.getUser().setPathTemplate("doppel-{usercode}-repo.git");

        assertThat(props.agentsUrl()).isEqualTo("http://172.17.1.56:3000/admin/agents-repo.git");
        assertThat(props.systemUrl()).isEqualTo("http://172.17.1.56:3000/admin/system-repo.git");
        assertThat(props.userUrl("admin")).isEqualTo("http://172.17.1.56:3000/admin/doppel-admin-repo.git");
    }

    @Test
    void userRegistryTracksFirstRegister() {
        GitDspaceUserRegistry registry = new GitDspaceUserRegistry();
        assertThat(registry.register("admin")).isTrue();
        assertThat(registry.register("admin")).isFalse();
        assertThat(registry.registeredUserCodes()).containsExactly("admin");
    }
}
