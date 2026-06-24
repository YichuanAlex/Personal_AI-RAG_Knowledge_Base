package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.chat.service.ChatTemplate;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;

/** 运行时 context 段 — 环境、工具、skills、patient-context 等。 */
final class ContextPromptBuilder extends AbsSysPromptBuilder {

    static final ContextPromptBuilder INSTANCE = new ContextPromptBuilder();

    private ContextPromptBuilder() {
        super("context");
    }

    @Override
    public String build(SysPromptContext ctx) {
        return joinSegments(SysPromptRegistry.CONTEXT, ctx);
    }

    static String buildContextSegment(ChatTemplate template, String modelId, String extraSystemPrompt, AgentInfo agent) {
        return INSTANCE.buildOrEmpty(new SysPromptContext(template, modelId, extraSystemPrompt, agent));
    }
}
