package com.winning.ihs.agentrt.chat.orchest;

import com.winning.ihs.agentrt.base.utils.GlobalBus;

import java.util.LinkedHashMap;
import java.util.Map;

/** SSE 进度广播 */
final class TodoOrchBroadcaster {

    private TodoOrchBroadcaster() { }

    static void broadcast(String eventType, TodoOrchProgress progress) {
        Map<String, Object> properties = progress.toMap();
        Map<String, Object> sseData = new LinkedHashMap<>();
        sseData.put("type", eventType);
        sseData.put("properties", properties);
        GlobalBus.INSTANCE.broadcast(eventType, sseData);
    }
}
