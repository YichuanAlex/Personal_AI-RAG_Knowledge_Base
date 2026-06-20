package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.core.config.AgentRTProp;

import java.util.List;

/** {@link ItfSysPromptBuilder} 可选基类 — 共享 i18n、标签包裹与片段拼接工具。 */
public abstract class AbsSysPromptBuilder implements ItfSysPromptBuilder {

    private final String segmentName;

    protected AbsSysPromptBuilder(String segmentName) {
        this.segmentName = segmentName;
    }

    @Override
    public String segmentName() {
        return segmentName;
    }

    protected final boolean zh() {
        return AgentRTProp.INSTANCE.isZh();
    }

    protected static String wrapTag(String tag, String body) {
        if (body == null || body.isBlank()) {
            return "";
        }
        return "\n\n<" + tag + ">\n" + body.trim() + "\n</" + tag + ">";
    }

    protected static void appendIfPresent(StringBuilder sb, String block) {
        if (block != null && !block.isBlank()) {
            sb.append(block);
        }
    }

    protected static String joinSegments(List<ItfSysPromptBuilder> builders, SysPromptContext ctx) {
        StringBuilder sb = new StringBuilder();
        for (ItfSysPromptBuilder builder : builders) {
            appendIfPresent(sb, builder.buildOrEmpty(ctx));
        }
        return sb.toString();
    }
}
