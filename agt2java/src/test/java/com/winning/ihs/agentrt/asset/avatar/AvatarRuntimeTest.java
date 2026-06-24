package com.winning.ihs.agentrt.asset.avatar;

import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.agent.AgentRegistry;
import com.winning.ihs.agentrt.asset.bundle.BundleAssets;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AvatarRuntimeTest {

    @AfterEach
    void tearDown() {
        AvatarRegistry.clear();
    }

    @BeforeEach
    void initAgentRegistry() {
        AgentRegistry.init();
    }

    @Test
    void ofAvatarHasInfoAndAssets() {
        AvatarInfo info = AvatarInfo.avatarBuilder()
                .name("emrwrt")
                .instanceId("emrwrt")
                .userId("admin")
                .avatarDir("emrwrt")
                .build();
        AvatarRegistry.register("admin", info);

        Avatar avatar = Avatar.of(info);

        assertThat(avatar).isNotNull();
        assertThat(avatar.userId()).isEqualTo("admin");
        assertThat(avatar.instanceId()).isEqualTo("emrwrt");
        assertThat(avatar.info()).isSameAs(info);
        assertThat(avatar.assets()).isNotNull();
        assertThat(avatar.assets()).isInstanceOf(BundleAssets.class);
    }

    @Test
    void resolveLoadsFromRegistry() {
        AvatarInfo info = AvatarInfo.avatarBuilder()
                .name("coach")
                .instanceId("coach")
                .userId("admin")
                .build();
        AvatarRegistry.register("admin", info);

        Avatar avatar = Avatar.resolve("admin", "coach");

        assertThat(avatar).isNotNull();
        assertThat(avatar.info()).isSameAs(info);
        assertThat(avatar.displayName()).isEqualTo("coach");
    }

    @Test
    void resolveReturnsNullForUnknownAvatar() {
        assertThat(Avatar.resolve("admin", "missing")).isNull();
    }

    @Test
    void getAndListDelegateToRegistry() {
        AvatarInfo a1 = AvatarInfo.avatarBuilder().name("a").instanceId("a").userId("u1").build();
        AvatarInfo a2 = AvatarInfo.avatarBuilder().name("b").instanceId("b").userId("u1").build();
        AvatarRegistry.registerAll("u1", List.of(a1, a2));

        assertThat(Avatar.get("u1", "a")).isSameAs(a1);
        assertThat(Avatar.list("u1")).containsExactlyInAnyOrder(a1, a2);
    }

    @Test
    void assetsForRoutesAvatarInfo() {
        AvatarInfo info = AvatarInfo.avatarBuilder()
                .name("coach")
                .instanceId("coach")
                .userId("admin")
                .build();

        assertThat(Avatar.assetsFor(info)).isNotNull();
    }

    @Test
    void assetsForRoutesPlainAgentInfo() {
        AgentInfo build = AgentRegistry.get("build");
        assertThat(Avatar.assetsFor(build)).isNotNull();
    }
}
