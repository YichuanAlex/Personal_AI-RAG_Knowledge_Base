package com.winning.ihs.agentrt.asset.avatar;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AvatarRegistryTest {

    @AfterEach
    void tearDown() {
        AvatarRegistry.clear();
    }

    @Test
    void registerAllAndGetByUserAndInstance() {
        AvatarInfo a1 = AvatarInfo.avatarBuilder()
                .name("emrwrt")
                .instanceId("emrwrt")
                .userId("admin")
                .build();
        AvatarInfo a2 = AvatarInfo.avatarBuilder()
                .name("coach")
                .instanceId("coach")
                .userId("admin")
                .build();

        AvatarRegistry.registerAll("admin", List.of(a1, a2));

        assertThat(AvatarRegistry.hasUser("admin")).isTrue();
        assertThat(AvatarRegistry.list("admin")).hasSize(2);
        assertThat(AvatarRegistry.getIfPresent("admin", "emrwrt")).isSameAs(a1);
        assertThat(AvatarRegistry.getIfPresent("admin", "coach")).isSameAs(a2);
        assertThat(AvatarRegistry.getIfPresent("admin", "coach")).isSameAs(a2);
    }

    @Test
    void invalidateUserRemovesEntries() {
        AvatarInfo avatar = AvatarInfo.avatarBuilder()
                .name("x")
                .instanceId("x")
                .userId("u1")
                .build();
        AvatarRegistry.register("u1", avatar);
        assertThat(AvatarRegistry.getIfPresent("u1", "x")).isNotNull();

        AvatarRegistry.invalidateUser("u1");
        assertThat(AvatarRegistry.hasUser("u1")).isFalse();
        assertThat(AvatarRegistry.getIfPresent("u1", "x")).isNull();
    }
}
