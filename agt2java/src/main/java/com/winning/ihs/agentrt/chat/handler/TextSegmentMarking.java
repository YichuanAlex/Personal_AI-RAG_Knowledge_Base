package com.winning.ihs.agentrt.chat.handler;

import com.winning.ihs.agentrt.base.model.MessagePart;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * text part 对用户可见性分段：过渡语（工具前说明）vs 最终回复。
 * 写入 {@code metadata.segment}，供 chatmsg 三区路由。
 */
public final class TextSegmentMarking {

    public static final String METADATA_KEY = "segment";
    public static final String TRANSITION = "transition";
    public static final String RESPONSE = "response";

    private TextSegmentMarking() {
    }

    public static void mark(MessagePart part, String segment) {
        if (part == null || segment == null || segment.isBlank()) {
            return;
        }
        Map<String, Object> meta = part.getMetadata();
        Map<String, Object> next = meta == null ? new LinkedHashMap<>() : new LinkedHashMap<>(meta);
        next.put(METADATA_KEY, segment);
        part.setMetadata(next);
    }
}
