package com.winning.ihs.agentrt.chat.group;

import java.util.concurrent.ConcurrentHashMap;

/** 会话级群组 direct 编排器实例注册表 */
final class GroupOrchRegistry {

    private static final ConcurrentHashMap<String, GroupOrch> INSTANCES = new ConcurrentHashMap<>();

    private GroupOrchRegistry() { }

    static GroupOrch forSession(String sessionId) {
        return INSTANCES.computeIfAbsent(sessionId, GroupOrch::new);
    }

    static void remove(String sessionId) {
        INSTANCES.remove(sessionId);
    }
}
