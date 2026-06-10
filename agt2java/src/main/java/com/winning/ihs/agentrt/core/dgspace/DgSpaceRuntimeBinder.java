package com.winning.ihs.agentrt.core.dgspace;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.base.service.AgentService;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.bundle.BundleRuntime;
import com.winning.ihs.agentrt.core.bundle.BundleScopeService;
import com.winning.ihs.agentrt.core.project.InstanceContext;

/** 将数字空间 SpaceRef 绑定到当前请求上下文 */
public final class DgSpaceRuntimeBinder {

    private DgSpaceRuntimeBinder() {}

    public static void bindForAgent(AgentInfo agent) {
        DgSpaceRuntimeContext.resolve(agent, RequestCtx.currentUserId())
                .ifPresentOrElse(ref -> {
                    RequestCtx.setDgSpaceRef(ref);
                    InstanceContext.set(ref.materialsRoot().toString());
                    if (BundleScopeService.INSTANCE != null && BundleRuntime.isDgSpaceEnabled()) {
                        BundleScopeService.INSTANCE.ensureScopeMcpsConnected(agent);
                    }
                }, () -> {
                    RequestCtx.setDgSpaceRef(null);
                    restoreSessionDirectory();
                });
    }

    public static void bindForAgentName(String agentName) {
        if (agentName == null || agentName.isBlank()) {
            RequestCtx.setDgSpaceRef(null);
            restoreSessionDirectory();
            return;
        }
        bindForAgent(AgentService.INSTANCE.getAgent(agentName));
    }

    private static void restoreSessionDirectory() {
        String sessionDir = RequestCtx.sessionDirectory();
        if (sessionDir != null && !sessionDir.isBlank()) {
            InstanceContext.set(sessionDir);
        }
    }
}
