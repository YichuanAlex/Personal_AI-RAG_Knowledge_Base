package com.winning.ihs.agentrt.core.avatar;

import com.winning.ihs.agentrt.core.agents.AgentInfo;

import java.util.Map;

/** Avatar 元数据辅助方法。 */
public final class AvatarHelper {

    private AvatarHelper() {}

    @SuppressWarnings("unchecked")
    public static boolean isAvatar(AgentInfo agent) {
        if (agent == null || agent.getOptions() == null) return false;
        Object avatar = agent.getOptions().get("__avatar");
        return avatar instanceof Map<?, ?>;
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> avatarMeta(AgentInfo agent) {
        if (!isAvatar(agent)) return null;
        return (Map<String, Object>) agent.getOptions().get("__avatar");
    }

    public static String avatarDisplayName(AgentInfo agent) {
        if (agent.getDisplayName() != null && !agent.getDisplayName().isBlank()) {
            return agent.getDisplayName();
        }
        Map<String, Object> meta = avatarMeta(agent);
        if (meta != null) {
            Object instanceName = meta.get("instanceName");
            if (instanceName instanceof String s && !s.isBlank()) return s;
        }
        return agent.getName();
    }
}