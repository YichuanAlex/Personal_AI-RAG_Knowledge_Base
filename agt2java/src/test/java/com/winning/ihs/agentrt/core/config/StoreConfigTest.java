package com.winning.ihs.agentrt.core.config;

import com.winning.ihs.agentrt.core.project.Storage;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class StoreConfigTest {

    @Test
    void aliasesMapToDbOrDisk() {
        StoreConfig store = new StoreConfig();
        store.setMode("cluster");
        assertThat(store.isDb()).isTrue();
        assertThat(store.getModeName()).isEqualTo("db");
        assertThat(store.legacyDeploymentMode()).isEqualTo("cluster");

        store.setMode("standalone");
        assertThat(store.isDisk()).isTrue();
        assertThat(store.getModeName()).isEqualTo("disk");
        assertThat(store.legacyDeploymentMode()).isEqualTo("standalone");
    }

    @Test
    void deploymentStoreModeMatchesConfiguration() {
        StoreConfig store = AgentRTProp.INSTANCE.getStore();
        String mode = AgentRTProp.INSTANCE.getDeployment().getMode();
        if ("cluster".equals(mode)) {
            assertThat(store.isDb()).isTrue();
            assertThat(store.getModeName()).isEqualTo("db");
            assertThat(store.legacyDeploymentMode()).isEqualTo("cluster");
        } else {
            assertThat(store.isDisk()).isTrue();
            assertThat(store.getModeName()).isEqualTo("disk");
            assertThat(store.legacyDeploymentMode()).isEqualTo("standalone");
        }
    }

    @Test
    void diskStoreMakesStorageStandalone() {
        StoreConfig original = AgentRTProp.INSTANCE.getStore();
        StoreConfig.Mode originalMode = original.getMode();
        try {
            AgentRTProp.INSTANCE.getStore().setMode("disk");
            assertThat(Storage.isStandalone()).isTrue();
        } finally {
            AgentRTProp.INSTANCE.getStore().setMode(
                    originalMode == StoreConfig.Mode.DB ? "db" : "disk");
        }
    }
}
