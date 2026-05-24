package com.winning.ihs.agentrt.core.project;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class InstanceContextTest {

    @AfterEach
    void tearDown() {
        InstanceContext.clear();
    }

    @Test
    void directoryPrefersRequestContextOverUserDir() {
        String mdt = "/Users/admin/Documents/agentrt/mdt-agt";
        InstanceContext.set(mdt);
        assertThat(Instance.directory()).isEqualTo(mdt);
    }

    @Test
    void runRestoresPreviousContext() {
        InstanceContext.set("/a");
        InstanceContext.run("/b", () -> assertThat(Instance.directory()).isEqualTo("/b"));
        assertThat(Instance.directory()).isEqualTo("/a");
    }
}
