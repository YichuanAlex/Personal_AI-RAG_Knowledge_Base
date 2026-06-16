package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.core.agents.AgentInfo;

/** 周期性 reminder — 委托能力路由 compact 块。 */
final class ReminderBuilder {

    private ReminderBuilder() {
    }

    static String buildReminder(String modelId, AgentInfo agent) {
        return CapabilityRoutingPromptBuilder.buildCompactReminder(agent);
    }
}
