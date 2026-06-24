package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.asset.agent.AgentInfo;

/** 周期性 reminder — compact 能力路由块。 */
public final class ReminderBuilder extends AbsSysPromptBuilder {

    static final ReminderBuilder INSTANCE = new ReminderBuilder();

    private ReminderBuilder() {
        super("reminder");
    }

    @Override
    public String build(SysPromptContext ctx) {
        if (PromptAgentSupport.isPlanAgent(ctx.agent())) {
            return ToolSearchRouteBuilder.buildPlanReminder();
        }
        return ToolSearchRouteBuilder.wrapCapabilityRouting(ctx.agent(), true);
    }

    public static String buildReminder(String modelId, AgentInfo agent) {
        return INSTANCE.buildOrEmpty(new SysPromptContext(null, modelId, null, agent));
    }
}
