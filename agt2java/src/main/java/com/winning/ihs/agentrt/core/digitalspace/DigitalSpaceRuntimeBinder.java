package com.winning.ihs.agentrt.core.digitalspace;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.base.service.AgentService;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.project.InstanceContext;

/** 将数字空间 SpaceRef 绑定到当前请求上下文。 */
public final class DigitalSpaceRuntimeBinder {

    private DigitalSpaceRuntimeBinder() {}

    public static void bindForAgent(AgentInfo agent) {
        DigitalSpaceRuntimeContext.resolve(agent, RequestCtx.currentUserId())
                .ifPresentOrElse(ref -> {
                    RequestCtx.setDigitalSpaceRef(ref);
                    InstanceContext.set(ref.materialsRoot().toString());
                }, () -> {
                    RequestCtx.setDigitalSpaceRef(null);
                    restoreSessionDirectory();
                });
    }

    public static void bindForAgentName(String agentName) {
        if (agentName == null || agentName.isBlank()) {
            RequestCtx.setDigitalSpaceRef(null);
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
