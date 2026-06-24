package com.winning.ihs.agentrt.chat.prompt;

import java.util.List;

/**
 * 系统提示片段构建契约。
 * <p>
 * 单个 builder 产出 0~1 段文本；需多段时覆盖 {@link #buildSegments(SysPromptContext)}。
 */
public interface ItfSysPromptBuilder {

    /** 片段标识，用于日志与单测定位。 */
    String segmentName();

    /** 构建片段；无内容时返回 {@code null} 或空串。 */
    String build(SysPromptContext ctx);

    /** 是否在当前上下文下参与构建；默认始终参与。 */
    default boolean applies(SysPromptContext ctx) {
        return true;
    }

    default String buildOrEmpty(SysPromptContext ctx) {
        if (!applies(ctx)) {
            return "";
        }
        String segment = build(ctx);
        return segment == null || segment.isBlank() ? "" : segment;
    }

    /** 默认单段；多段 builder 覆盖此方法。 */
    default List<String> buildSegments(SysPromptContext ctx) {
        String segment = buildOrEmpty(ctx);
        return segment.isBlank() ? List.of() : List.of(segment);
    }
}
