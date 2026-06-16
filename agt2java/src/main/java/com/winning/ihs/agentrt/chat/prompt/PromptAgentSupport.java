package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.core.agents.AgentInfo;

/** agent 类型判定 — prompt 构建共享。 */
final class PromptAgentSupport {

    private PromptAgentSupport() {
    }

    static boolean isPlanAgent(AgentInfo agent) {
        return agent != null && "plan".equalsIgnoreCase(agent.getName());
    }
}
