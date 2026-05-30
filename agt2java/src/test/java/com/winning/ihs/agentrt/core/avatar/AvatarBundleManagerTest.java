package com.winning.ihs.agentrt.core.avatar;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.AvatarAuthConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class AvatarBundleManagerTest {

    @TempDir
    Path tempDir;

    private String originalRootDir;
    private String originalRepoRoot;
    private String originalUsersBaseUrl;
    private String originalAvatarRepoBaseUrl;

    @BeforeEach
    void saveConfig() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        originalRootDir = props.getDeployment().getRootDir();
        originalRepoRoot = props.getDigitalSpace().getRepoRoot();
        originalUsersBaseUrl = props.getDigitalSpace().getUsers().getBaseUrl();
        originalAvatarRepoBaseUrl = props.getAvatar().getRepoBaseUrl();
    }

    @AfterEach
    void restoreConfig() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.getDeployment().setRootDir(originalRootDir);
        props.getDigitalSpace().setRepoRoot(originalRepoRoot);
        props.getDigitalSpace().getUsers().setBaseUrl(originalUsersBaseUrl);
        props.getAvatar().setRepoBaseUrl(originalAvatarRepoBaseUrl);
    }

    @Test
    void fromConfigUsesDigitalSpaceUsersWhenAvatarYamlAbsent() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.getDeployment().setRootDir(tempDir.toString());
        props.getDigitalSpace().setRepoRoot("avatar-spaces/repos");
        props.getDigitalSpace().getUsers().setEnabled(true);
        props.getDigitalSpace().getUsers().setBaseUrl("http://example.com/admin");
        AvatarAuthConfig auth = new AvatarAuthConfig();
        auth.setUsername("u");
        auth.setPassword("p");
        props.getDigitalSpace().setAuth(auth);
        props.getAvatar().setRepoBaseUrl(null);

        AvatarBundleManager manager = AvatarBundleManager.fromConfig();
        assertThat(manager).isNotNull();
        assertThat(manager.getLocalPath("zhangsan")).isEqualTo(
                tempDir.resolve("avatar-spaces/repos/users/zhangsan").toAbsolutePath().normalize());
    }
}
