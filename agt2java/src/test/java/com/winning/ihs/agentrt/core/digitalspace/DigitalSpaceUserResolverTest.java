package com.winning.ihs.agentrt.core.digitalspace;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class DigitalSpaceUserResolverTest {

    @TempDir
    Path tempDir;

    private String originalRootDir;
    private String originalRepoRoot;
    private String originalMode;
    private String originalUrlTemplate;

    @BeforeEach
    void setUp() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        originalRootDir = props.getRootDir();
        originalRepoRoot = props.getDigitalSpace().getRepoRoot();
        originalMode = props.getDeployment().getMode();
        originalUrlTemplate = props.getDigitalSpace().getUsers().getUrlTemplate();

        props.setRootDir(tempDir.toString());
        props.getDeployment().setMode("standalone");
        props.getDigitalSpace().setRepoRoot("dspace");
        props.getDigitalSpace().getUsers().setBaseUrl("http://example.invalid/admin");
        props.getDigitalSpace().getUsers().setUrlTemplate("{base}/user-{username}-repo.git");
    }

    @AfterEach
    void tearDown() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(originalRootDir);
        props.getDigitalSpace().setRepoRoot(originalRepoRoot);
        props.getDeployment().setMode(originalMode);
        props.getDigitalSpace().getUsers().setUrlTemplate(originalUrlTemplate);
    }

    @Test
    void resolveUsernameFallsBackToUserIdWithoutDb() {
        assertThat(DigitalSpaceUserResolver.resolveUsername("tester_user")).isEqualTo("tester_user");
    }

    @Test
    void localDirKeyUsesUsername() {
        assertThat(DigitalSpaceUserResolver.localDirKey("tester_user")).isEqualTo("tester_user");
    }

    @Test
    void userRepoPathUsesUsernameSegment() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        Path path = DigitalSpacePathResolver.userRepo(props, "tester_user");
        assertThat(path).isEqualTo(
                tempDir.resolve("dspace/users/tester_user").toAbsolutePath().normalize());
    }

    @Test
    void resolveUrlUsesUsernameInTemplate() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        String url = props.getDigitalSpace().getUsers().resolveUrl("tester_user");
        assertThat(url).isEqualTo("http://example.invalid/admin/user-tester_user-repo.git");
    }
}
