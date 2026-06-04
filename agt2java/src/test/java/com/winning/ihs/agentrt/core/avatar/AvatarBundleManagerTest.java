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
        originalRootDir = props.getRootDir();
        originalRepoRoot = props.getDigitalSpace().getRepoRoot();
        originalUsersBaseUrl = props.getDigitalSpace().getDoppel().getBaseUrl();
        originalAvatarRepoBaseUrl = props.getAvatar().getRepoBaseUrl();
    }

    @AfterEach
    void restoreConfig() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(originalRootDir);
        props.getDigitalSpace().setRepoRoot(originalRepoRoot);
        props.getDigitalSpace().getDoppel().setBaseUrl(originalUsersBaseUrl);
        props.getAvatar().setRepoBaseUrl(originalAvatarRepoBaseUrl);
    }

    @Test
    void fromConfigUsesDigitalSpaceDoppelWhenAvatarYamlAbsent() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(tempDir.toString());
        props.getDigitalSpace().setRepoRoot("avatar-spaces/repos");
        props.getDigitalSpace().getDoppel().setLocal("doppel");
        props.getDigitalSpace().getDoppel().setEnabled(true);
        props.getDigitalSpace().getDoppel().setBaseUrl("http://example.com/admin");
        AvatarAuthConfig auth = new AvatarAuthConfig();
        auth.setUsername("u");
        auth.setPassword("p");
        props.getDigitalSpace().setAuth(auth);
        props.getAvatar().setRepoBaseUrl(null);

        AvatarBundleManager manager = AvatarBundleManager.fromConfig();
        assertThat(manager).isNotNull();
        assertThat(manager.getLocalPath("zhangsan")).isEqualTo(
                tempDir.resolve("avatar-spaces/repos/doppel/zhangsan").toAbsolutePath().normalize());
    }
}
