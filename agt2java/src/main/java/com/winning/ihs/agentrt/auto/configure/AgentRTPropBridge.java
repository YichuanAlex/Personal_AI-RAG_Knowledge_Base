package com.winning.ihs.agentrt.auto.configure;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.springframework.stereotype.Component;

@Component
public class AgentRTPropBridge {

    public AgentRTPropBridge(AgentRTProperties properties) {
        syncToLegacyProp(properties);
    }

    public static void syncToLegacyProp(AgentRTProperties properties) {
        AgentRTProp.INSTANCE.applyFromSpring(properties);
    }
}
