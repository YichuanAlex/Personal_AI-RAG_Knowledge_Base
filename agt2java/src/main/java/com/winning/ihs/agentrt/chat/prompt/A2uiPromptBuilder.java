package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.chat.resolve.A2uiPrompt;

import java.util.List;

/** A2UI 指令 — 0~N 段。 */
final class A2uiPromptBuilder extends AbsSysPromptBuilder {

    static final A2uiPromptBuilder INSTANCE = new A2uiPromptBuilder();

    private A2uiPromptBuilder() {
        super("a2ui");
    }

    @Override
    public String build(SysPromptContext ctx) {
        return "";
    }

    @Override
    public List<String> buildSegments(SysPromptContext ctx) {
        return A2uiPrompt.instructions(ctx.agent()).stream()
                .filter(segment -> segment != null && !segment.isBlank())
                .toList();
    }
}
