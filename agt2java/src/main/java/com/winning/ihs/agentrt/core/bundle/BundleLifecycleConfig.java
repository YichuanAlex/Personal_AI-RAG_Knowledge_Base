package com.winning.ihs.agentrt.core.bundle;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.dgspace.DgSpaceRepoType;
import com.winning.ihs.agentrt.core.dgspace.DgSpaceSyncService;
import org.springframework.context.annotation.Configuration;

import jakarta.annotation.PostConstruct;

/** 数字空间 Bundle 启动：确保 system/agents Git checkout 就绪。 */
@Configuration
public class BundleLifecycleConfig {

    @PostConstruct
    public void init() {
        var log = org.slf4j.LoggerFactory.getLogger(BundleLifecycleConfig.class);
        AgentRTProp props = AgentRTProp.INSTANCE;
        if (!props.getDgSpace().isConfigured() && !BundleRuntime.isDgSpaceEnabled()) {
            return;
        }
        try {
            if (props.getDgSpace().getSystem().isConfigured()) {
                DgSpaceSyncService.ensureRepo(props, DgSpaceRepoType.SYSTEM, null);
            }
            if (props.getDgSpace().getAgents().isConfigured()) {
                DgSpaceSyncService.ensureRepo(props, DgSpaceRepoType.AGENTS, null);
            }
        } catch (Exception e) {
            log.warn("Digital space ensure on startup failed: {}", e.getMessage());
        }
    }
}
