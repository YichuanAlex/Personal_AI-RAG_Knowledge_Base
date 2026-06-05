package com.winning.ihs.agentrt.core.digitalspace;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.AvatarAuthConfig;
import com.winning.ihs.agentrt.core.config.AvatarConfig;
import com.winning.ihs.agentrt.core.config.BundleConfig;
import com.winning.ihs.agentrt.core.config.BundleGitConfig;
import com.winning.ihs.agentrt.core.config.DigitalSpaceConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DigitalSpaceLegacyBridgeTest {

    private DigitalSpaceConfig originalDigitalSpace;
    private List<BundleConfig> originalBundles;
    private AvatarConfig originalAvatar;

    @BeforeEach
    void saveProps() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        originalDigitalSpace = props.getDigitalSpace();
        originalBundles = props.getBundles();
        originalAvatar = props.getAvatar();
    }

    @AfterEach
    void restoreProps() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setDigitalSpace(originalDigitalSpace);
        props.setBundles(originalBundles);
        if (originalAvatar != null) {
            props.getAvatar().setRepoBaseUrl(originalAvatar.getRepoBaseUrl());
            props.getAvatar().setCacheDir(originalAvatar.getCacheDir());
            props.getAvatar().setCacheTtl(originalAvatar.getCacheTtl());
            props.getAvatar().setMaxCachedUsers(originalAvatar.getMaxCachedUsers());
            props.getAvatar().setPullInterval(originalAvatar.getPullInterval());
            props.getAvatar().setAuth(originalAvatar.getAuth());
        }
    }

    @Test
    void applyReturnsEarlyWhenDigitalSpaceAlreadyConfigured() {
        DigitalSpaceConfig ds = new DigitalSpaceConfig();
        ds.getAgents().setUrl("http://example/agents.git");

        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setDigitalSpace(ds);
        props.setBundles(List.of(bundleWithGit("http://legacy/bundle.git")));

        DigitalSpaceLegacyBridge.apply(props);

        assertThat(ds.getAgents().getUrl()).isEqualTo("http://example/agents.git");
    }

    @Test
    void mapsBundlesGitToAgentsRepo() {
        DigitalSpaceConfig ds = new DigitalSpaceConfig();
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setDigitalSpace(ds);
        props.setBundles(List.of(bundleWithGit("http://172.17.1.56:3000/admin/agent-bundle.git")));
        props.getAvatar().setRepoBaseUrl(null);

        DigitalSpaceLegacyBridge.apply(props);

        assertThat(ds.isConfigured()).isTrue();
        assertThat(ds.getAgents().getUrl()).isEqualTo("http://172.17.1.56:3000/admin/agent-bundle.git");
        assertThat(ds.getAgents().getBranch()).isEqualTo("develop");
        assertThat(ds.getAgents().isEnabled()).isTrue();
        assertThat(ds.getDoppel().isConfigured()).isFalse();
    }

    @Test
    void mapsAvatarToUsersRepoAndSync() {
        DigitalSpaceConfig ds = new DigitalSpaceConfig();
        AvatarConfig avatar = new AvatarConfig();
        avatar.setRepoBaseUrl("http://172.17.1.56:3000/admin");
        avatar.setCacheDir(".run/avatar-bundles");
        avatar.setCacheTtl(7200);
        avatar.setMaxCachedUsers(100);
        avatar.setPullInterval(600);
        AvatarAuthConfig auth = new AvatarAuthConfig();
        auth.setUsername("u");
        auth.setPassword("p");
        avatar.setAuth(auth);

        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setDigitalSpace(ds);
        props.setBundles(List.of());
        props.getAvatar().setRepoBaseUrl(avatar.getRepoBaseUrl());
        props.getAvatar().setCacheDir(avatar.getCacheDir());
        props.getAvatar().setCacheTtl(avatar.getCacheTtl());
        props.getAvatar().setMaxCachedUsers(avatar.getMaxCachedUsers());
        props.getAvatar().setPullInterval(avatar.getPullInterval());
        props.getAvatar().setAuth(avatar.getAuth());

        DigitalSpaceLegacyBridge.apply(props);

        assertThat(ds.getDoppel().getBaseUrl()).isEqualTo("http://172.17.1.56:3000/admin");
        assertThat(ds.getDoppel().isEnabled()).isTrue();
        assertThat(ds.getSync().getCacheTtl()).isEqualTo(7200);
        assertThat(ds.getSync().getMaxCachedUsers()).isEqualTo(100);
        assertThat(ds.getSync().getPullInterval()).isEqualTo(600);
        assertThat(ds.getAuth()).isNotNull();
        assertThat(ds.getAuth().getUsername()).isEqualTo("u");
        assertThat(ds.getRepoRoot()).isEqualTo(".run/avatar-spaces/repos");
    }

    @Test
    void inferRepoRootFromRunAvatarBundles() {
        assertThat(DigitalSpaceLegacyBridge.inferRepoRootFromCacheDir(".run/avatar-bundles"))
                .isEqualTo(".run/avatar-spaces/repos");
        assertThat(DigitalSpaceLegacyBridge.inferRepoRootFromCacheDir("/data/proj/.run/avatar-bundles"))
                .isEqualTo("/data/proj/.run/avatar-spaces/repos");
    }

    @Test
    void inferRepoRootFromRootLevelAvatarBundles() {
        assertThat(DigitalSpaceLegacyBridge.inferRepoRootFromCacheDir("/data/agentcc/avatar-bundles"))
                .isEqualTo("avatar-spaces/repos");
    }

    @Test
    void inferRepoRootReturnsNullWhenNotAvatarBundles() {
        assertThat(DigitalSpaceLegacyBridge.inferRepoRootFromCacheDir("/tmp/other-cache")).isNull();
        assertThat(DigitalSpaceLegacyBridge.inferRepoRootFromCacheDir(null)).isNull();
    }

    private static BundleConfig bundleWithGit(String url) {
        BundleGitConfig git = new BundleGitConfig();
        git.setUrl(url);
        git.setBranch("develop");
        BundleConfig bundle = new BundleConfig();
        bundle.setEnabled(true);
        bundle.setGit(git);
        return bundle;
    }
}
