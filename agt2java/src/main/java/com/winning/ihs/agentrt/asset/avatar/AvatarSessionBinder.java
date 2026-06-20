package com.winning.ihs.agentrt.asset.avatar;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.project.Storage;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 会话与数字分身绑定 — 对应 TS AvatarSessionBinder.ts。
 */
public class AvatarSessionBinder {
    private static final Logger log = LoggerFactory.getLogger(AvatarSessionBinder.class);

    private record Binding(String instanceId, String userId) {}

    private AvatarSessionBinder() {}

    public static void bindIfNeeded(String sessionId, String agentName) {
        try {
            String userId = RequestCtx.currentUserId();
            if (userId == null || userId.isBlank()) return;
            AvatarInfo avatar = Avatar.get(userId, agentName);
            if (avatar == null) return;
            Map<String, String> binding = new LinkedHashMap<>();
            binding.put("instanceId", agentName);
            binding.put("userId", userId);
            Storage.write(new String[]{"avatar_binding", sessionId}, binding);
        } catch (Exception e) {
            log.warn("AvatarSessionBinder.bindIfNeeded failed for session={}, agent={}: {}", sessionId, agentName, e.getMessage());
        }
    }

    public static void unbindIfNeeded(String sessionId, String agentName) {
        try {
            Binding binding = readBinding(sessionId);
            if (binding == null) return;
            String userId = RequestCtx.currentUserId();
            if (userId == null || userId.isBlank()) return;
            AvatarInfo avatar = Avatar.get(userId, agentName);
            if (avatar != null) return;
            Storage.remove(new String[]{"avatar_binding", sessionId});
        } catch (Exception e) {
            log.warn("AvatarSessionBinder.unbindIfNeeded failed for session={}, agent={}: {}", sessionId, agentName, e.getMessage());
        }
    }

    public static String getBoundAvatar(String sessionId) {
        Binding binding = readBinding(sessionId);
        return binding != null ? binding.instanceId() : null;
    }

    @SuppressWarnings("unchecked")
    private static Binding readBinding(String sessionId) {
        try {
            Map<String, Object> raw = Storage.read(new String[]{"avatar_binding", sessionId}, Map.class);
            if (raw == null) return null;
            Object instanceId = raw.get("instanceId");
            Object userId = raw.get("userId");
            if (instanceId instanceof String i && userId instanceof String u) {
                return new Binding(i, u);
            }
        } catch (Storage.NotFoundError ignored) {
        } catch (Exception ignored) {
        }
        return null;
    }
}
