package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.chat.group.GroupSessionState;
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
        clearCoordinatorAutoBindOptOut(sessionId);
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
     * 会话是否处于显式群会商（bind + {@link GroupSessionState#start}），
     * 而非仅残留 binding 或 prompt 路径 silent auto-bind。
     */
    public static boolean isGroupConsultationActive(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return false;
        String bound = getBoundGroup(sessionId);
        if (bound == null) return false;
        GroupSessionState.restoreIfPresent(sessionId);
        GroupSessionState gdc = GroupSessionState.forSession(sessionId);
        return gdc.isConsultationActive() && bound.equals(gdc.getGroupId());
    }

    /** 切回单智能体：解绑、禁止 auto-bind、清除 GSS。 */
    public static void stopGroupConsultation(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return;
        unbind(sessionId);
        markCoordinatorAutoBindOptOut(sessionId);
        GroupSessionState.forSession(sessionId).stopConsultation();
    }

    /**
     * 用户显式切回单智能体（POST /group/stop）后，禁止总管 agent 再次 auto-bind。
     */
    public static void markCoordinatorAutoBindOptOut(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return;
        Storage.write(new String[]{"group_coordinator_auto_bind_opt_out", sessionId}, Boolean.TRUE);
    }

    public static void clearCoordinatorAutoBindOptOut(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return;
        try {
            Storage.remove(new String[]{"group_coordinator_auto_bind_opt_out", sessionId});
        } catch (Exception ignored) {
        }
    }

    public static boolean isCoordinatorAutoBindOptOut(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return false;
        try {
            Object raw = Storage.read(new String[]{"group_coordinator_auto_bind_opt_out", sessionId}, Object.class);
            return raw instanceof Boolean b && b;
        } catch (Storage.NotFoundError ignored) {
            return false;
        } catch (Exception ignored) {
            return false;
        }
    }

    /**
     * 仅恢复已显式启动的群会商，不再因 coordinator agent 静默 auto-bind。
     *
     * @return 活跃会商 groupId；否则 null
     */
    public static String ensureBoundForCoordinatorAgent(String sessionId, String agentName) {
        if (sessionId == null || sessionId.isBlank()) return null;
        if (isCoordinatorAutoBindOptOut(sessionId)) {
            return null;
        }
        if (!isGroupConsultationActive(sessionId)) {
            return null;
        }
        GroupSessionState.restoreIfPresent(sessionId);
        return getBoundGroup(sessionId);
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
