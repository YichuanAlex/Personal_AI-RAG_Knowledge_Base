package com.winning.ihs.agentrt.auto.configure;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AgentRTPropBridgeTest {

    @Test
    void syncsRootDirFromProperties() {
        String previous = AgentRTProp.INSTANCE.getRootDir();
        try {
            AgentRTProperties props = new AgentRTProperties();
            props.setRootDir("/tmp/agentrt-bridge-test");
            AgentRTPropBridge.syncToLegacyProp(props);
            assertThat(AgentRTProp.INSTANCE.getRootDir()).isEqualTo("/tmp/agentrt-bridge-test");
        } finally {
            AgentRTProp.INSTANCE.setRootDir(previous);
        }
    }
}
