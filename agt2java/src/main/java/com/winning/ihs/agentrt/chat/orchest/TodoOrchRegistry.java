package com.winning.ihs.agentrt.chat.orchest;

import java.util.concurrent.ConcurrentHashMap;

/** 会话级编排器实例注册表 */
final class TodoOrchRegistry {

    private static final ConcurrentHashMap<String, TodoOrchestrator> INSTANCES = new ConcurrentHashMap<>();

    private TodoOrchRegistry() { }

    static TodoOrchestrator forSession(String sessionId) {
        return INSTANCES.computeIfAbsent(sessionId, TodoOrchestrator::new);
    }

    static void remove(String sessionId) {
        INSTANCES.remove(sessionId);
    }
}
