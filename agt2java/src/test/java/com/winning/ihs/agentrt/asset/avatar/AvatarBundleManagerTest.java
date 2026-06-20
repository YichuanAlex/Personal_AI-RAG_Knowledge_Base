package com.winning.ihs.agentrt.asset.avatar;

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
        originalRepoRoot = props.getDgSpace().getRepoRoot();
        originalUsersBaseUrl = props.getDgSpace().getDoppel().getBaseUrl();
        originalAvatarRepoBaseUrl = props.getAvatar().getRepoBaseUrl();
    }

    @AfterEach
    void restoreConfig() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(originalRootDir);
        props.getDgSpace().setRepoRoot(originalRepoRoot);
        props.getDgSpace().getDoppel().setBaseUrl(originalUsersBaseUrl);
        props.getAvatar().setRepoBaseUrl(originalAvatarRepoBaseUrl);
    }

    @Test
    void fromConfigUsesDgSpaceDoppelWhenAvatarYamlAbsent() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(tempDir.toString());
        props.getDgSpace().setRepoRoot("avatar-spaces/repos");
        props.getDgSpace().getDoppel().setLocal("doppel");
        props.getDgSpace().getDoppel().setEnabled(true);
        props.getDgSpace().getDoppel().setBaseUrl("http://example.com/admin");
        AvatarAuthConfig auth = new AvatarAuthConfig();
        auth.setUsername("u");
        auth.setPassword("p");
        props.getDgSpace().setAuth(auth);
        props.getAvatar().setRepoBaseUrl(null);

        AvatarBundleManager manager = AvatarBundleManager.fromConfig();
        assertThat(manager).isNotNull();
        assertThat(manager.getLocalPath("zhangsan")).isEqualTo(
                tempDir.resolve("avatar-spaces/repos/doppel/zhangsan").toAbsolutePath().normalize());
    }
}
