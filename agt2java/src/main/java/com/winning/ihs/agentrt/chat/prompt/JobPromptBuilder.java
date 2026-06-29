package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.chat.resolve.JobPrompt;

import java.util.List;

/** Job 指令段 — 0~N 段，对齐 {@link A2uiPromptBuilder}。 */
final class JobPromptBuilder extends AbsSysPromptBuilder {

    static final JobPromptBuilder INSTANCE = new JobPromptBuilder();

    private JobPromptBuilder() {
        super("job");
    }

    @Override
    public String build(SysPromptContext ctx) {
        return "";
    }

    @Override
    public List<String> buildSegments(SysPromptContext ctx) {
        return JobPrompt.instructions(ctx.agent()).stream()
                .filter(segment -> segment != null && !segment.isBlank())
                .toList();
    }
}
