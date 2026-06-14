package com.winning.ihs.agentrt.auto.configure;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.PropertiesConfigurationBinder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class AgentRTConfigurationBinder {

    private static final Logger log = LoggerFactory.getLogger(AgentRTConfigurationBinder.class);

    public AgentRTConfigurationBinder(Environment env, AgentRTProperties springProps) {
        PropertiesConfigurationBinder.bind(env, AgentRTProp.INSTANCE);
        AgentRTPropBridge.syncToLegacyProp(springProps);
        var props = AgentRTProp.INSTANCE;
        var memory = props.getMemory();
        log.info(
                "AgentRT config bound: defaultAgent={}, enabledProviders={}, memory.enabled={}, jobs.extract={}, jobs.consolidate={}, jobs.maintain={}",
                props.getDefaultAgent(),
                props.getEnabledProviders(),
                memory.isEnabled(),
                memory.getJobs().getExtract().isEnabled(),
                memory.getJobs().getConsolidate().isEnabled(),
                memory.getJobs().getMaintain().isEnabled());
    }
}
