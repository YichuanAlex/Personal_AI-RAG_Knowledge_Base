package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.base.utils.GlobalBus;

import java.util.LinkedHashMap;
import java.util.Map;

/** 群组 SSE 事件统一为前端可解析的 {@code {type, properties}} 格式。 */
public final class GroupSseHelper {

    private GroupSseHelper() {}

    public static void broadcast(String eventType, Map<String, Object> properties) {
        if (GlobalBus.INSTANCE == null) return;
        Map<String, Object> sse = new LinkedHashMap<>();
        sse.put("type", eventType);
        sse.put("properties", properties != null ? properties : Map.of());
        GlobalBus.INSTANCE.broadcast(eventType, sse);
    }
}
