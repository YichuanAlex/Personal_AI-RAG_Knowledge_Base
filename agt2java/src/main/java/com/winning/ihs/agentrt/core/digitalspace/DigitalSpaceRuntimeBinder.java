package com.winning.ihs.agentrt.core.digitalspace;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.base.service.AgentService;
import com.winning.ihs.agentrt.core.agents.AgentInfo;

/** 将数字空间 SpaceRef 绑定到当前请求上下文。 */
public final class DigitalSpaceRuntimeBinder {

    private DigitalSpaceRuntimeBinder() {}

    public static void bindForAgent(AgentInfo agent) {
        DigitalSpaceRuntimeContext.resolve(agent, RequestCtx.currentUserId())
                .ifPresentOrElse(RequestCtx::setDigitalSpaceRef, () -> RequestCtx.setDigitalSpaceRef(null));
    }

    public static void bindForAgentName(String agentName) {
        if (agentName == null || agentName.isBlank()) {
            RequestCtx.setDigitalSpaceRef(null);
            return;
        }
        bindForAgent(AgentService.INSTANCE.getAgent(agentName));
    }
}
