package com.winning.ihs.agentrt.core.config;

import com.winning.ihs.agentrt.core.project.Storage;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class StoreConfigTest {

    @Test
    void aliasesMapToDbOrDisk() {
        StoreConfig store = new StoreConfig();
        store.setMode("db");
        assertThat(store.isDb()).isTrue();
        assertThat(store.getModeName()).isEqualTo("db");

        store.setMode("disk");
        assertThat(store.isDisk()).isTrue();
        assertThat(store.getModeName()).isEqualTo("disk");
    }

    @Test
    void storeModeMatchesConfiguration() {
        StoreConfig store = AgentRTProp.INSTANCE.getStore();
        if (store.isDb()) {
            assertThat(store.getModeName()).isEqualTo("db");
        } else {
            assertThat(store.getModeName()).isEqualTo("disk");
        }
    }

    @Test
    @Disabled("Storage ClassNotFoundException")
    void diskStoreMakesStorageStandalone() {
        StoreConfig original = AgentRTProp.INSTANCE.getStore();
        StoreConfig.Mode originalMode = original.getMode();
        try {
            AgentRTProp.INSTANCE.getStore().setMode("disk");
            assertThat(Storage.isDisk()).isTrue();
        } finally {
            AgentRTProp.INSTANCE.getStore().setMode(
                    originalMode == StoreConfig.Mode.DB ? "db" : "disk");
        }
    }
}
