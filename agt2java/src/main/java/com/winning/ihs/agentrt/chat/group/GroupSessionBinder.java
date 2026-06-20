package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.chat.hoster.GroupDiscussionController;
import com.winning.ihs.agentrt.asset.group.GroupInfo;
import com.winning.ihs.agentrt.asset.group.GroupRegistry;
import com.winning.ihs.agentrt.core.project.Storage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 会话与群组绑定 — 把 {@code groupId} 关联到会话，供 prompt 注入与编排读取。
 *
 * <p>仿 {@code AvatarSessionBinder}，绑定信息写入 {@code Storage["group_binding", sessionId]}。
 */
public final class GroupSessionBinder {

    private static final Logger log = LoggerFactory.getLogger(GroupSessionBinder.class);

    private GroupSessionBinder() {}

    /** 绑定会话到群组；groupId 不存在时忽略。 */
    public static void bind(String sessionId, String groupId) {
        if (sessionId == null || sessionId.isBlank() || groupId == null || groupId.isBlank()) return;
        GroupInfo info = GroupRegistry.get(groupId);
        if (info == null) {
            log.warn("GroupSessionBinder.bind: group not found {}", groupId);
            return;
        }
        Map<String, String> binding = new LinkedHashMap<>();
        binding.put("groupId", groupId);
        Storage.write(new String[]{"group_binding", sessionId}, binding);
    }

    public static void unbind(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return;
        try {
            Storage.remove(new String[]{"group_binding", sessionId});
        } catch (Exception ignored) {
        }
    }

    /**
     * 若会话尚未绑定群组，且 {@code agentName} 为某群组总管，则自动绑定并启动会商推进器。
     *
     * @return 绑定后的 groupId；无法绑定则返回 null
     */
    public static String ensureBoundForCoordinatorAgent(String sessionId, String agentName) {
        if (sessionId == null || sessionId.isBlank()) return null;
        String existing = getBoundGroup(sessionId);
        if (existing != null) {
            GroupDiscussionController.restoreIfPresent(sessionId);
            return existing;
        }
        GroupInfo group = GroupRegistry.findByCoordinatorAgent(agentName);
        if (group == null) return null;
        bind(sessionId, group.getId());
        GroupDiscussionController.forSession(sessionId).start(group.getId());
        log.info("Auto-bound session {} to group {} (coordinator {})", sessionId, group.getId(), agentName);
        return group.getId();
    }

    /** 读取会话绑定的 groupId，无则返回 null。 */
    @SuppressWarnings("unchecked")
    public static String getBoundGroup(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return null;
        try {
            Map<String, Object> raw = Storage.read(new String[]{"group_binding", sessionId}, Map.class);
            if (raw != null && raw.get("groupId") instanceof String g && !g.isBlank()) {
                return g;
            }
        } catch (Storage.NotFoundError ignored) {
        } catch (Exception ignored) {
        }
        return null;
    }
}
