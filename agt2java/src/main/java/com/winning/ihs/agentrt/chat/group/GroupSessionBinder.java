package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.asset.group.GroupInfo;
import com.winning.ihs.agentrt.asset.group.GroupRegistry;
import com.winning.ihs.agentrt.base.store.SessionGroupData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 会话 ↔ 群定义的绑定入口。
 *
 * <p>持久化：仅 {@code groupId} + {@code active} 写入 {@link SessionGroupData}（{@code session.data.group}）。
 * 运行时 relay 队列、phase 等由 {@link GroupSessionState} 纯内存维护。
 *
 * <p>典型调用链：
 * <ul>
 *   <li>前台 {@code POST /group/start} 或 {@code prompt_async.group} → {@link #bind} + {@link GroupSessionState#start}</li>
 *   <li>编排 / prompt 注入 → {@link #getBoundGroup}、{@link #isGroupConsultationActive}</li>
 *   <li>用户切回单 agent → {@link #stopGroupConsultation}</li>
 * </ul>
 */
public final class GroupSessionBinder {

    private static final Logger log = LoggerFactory.getLogger(GroupSessionBinder.class);

    private GroupSessionBinder() {}

    /**
     * 记录 session 属于哪个群（{@code active=false}，待 {@link GroupSessionState#start} 激活会商）。
     */
    public static void bind(String sessionId, String groupId) {
        if (sessionId == null || sessionId.isBlank() || groupId == null || groupId.isBlank()) return;
        GroupInfo info = GroupRegistry.get(groupId);
        if (info == null) {
            log.warn("GroupSessionBinder.bind: group not found {}", groupId);
            return;
        }
        clearCoordinatorAutoBindOptOut(sessionId);
        SessionGroupData.writeGroup(sessionId, groupId, false);
    }

    /** 清除 {@code session.data.group}，不触碰内存中的 GSS（由 {@link #stopGroupConsultation} 一并处理）。 */
    public static void unbind(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return;
        SessionGroupData.writeGroup(sessionId, null, false);
    }

    /**
     * 群会商是否真正进行中：{@code session.data.group.active=true} 且内存 GSS 已 {@code start} 且 groupId 一致。
     */
    public static boolean isGroupConsultationActive(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return false;
        SessionGroupData.GroupState state = SessionGroupData.readGroup(sessionId);
        if (state == null || !state.active()) return false;
        GroupSessionState gdc = GroupSessionState.forSession(sessionId);
        return gdc.isConsultationActive() && state.id().equals(gdc.getGroupId());
    }

    /** 用户切回单智能体：清绑定、标记 opt-out、重置 GSS。 */
    public static void stopGroupConsultation(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return;
        unbind(sessionId);
        markCoordinatorAutoBindOptOut(sessionId);
        GroupSessionState.forSession(sessionId).stopConsultation();
    }

    /** 用户显式退群后，禁止总管 agent 再次静默绑定。 */
    public static void markCoordinatorAutoBindOptOut(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return;
        SessionGroupData.writeCoordinatorAutoBindOptOut(sessionId, true);
    }

    public static void clearCoordinatorAutoBindOptOut(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return;
        SessionGroupData.writeCoordinatorAutoBindOptOut(sessionId, false);
    }

    public static boolean isCoordinatorAutoBindOptOut(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return false;
        return SessionGroupData.isCoordinatorAutoBindOptOut(sessionId);
    }

    /**
     * 总管 agent 路径下确认群绑定仍有效（已退群或 opt-out 时返回 null）。
     */
    public static String ensureBoundForCoordinatorAgent(String sessionId, String agentName) {
        if (sessionId == null || sessionId.isBlank()) return null;
        if (isCoordinatorAutoBindOptOut(sessionId)) {
            return null;
        }
        if (!isGroupConsultationActive(sessionId)) {
            return null;
        }
        return getBoundGroup(sessionId);
    }

    /** 读取 session 绑定的 groupId；仅 bind 未 start 时也可能有 id 但 {@link #isGroupConsultationActive} 为 false。 */
    public static String getBoundGroup(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return null;
        SessionGroupData.GroupState state = SessionGroupData.readGroup(sessionId);
        return state != null ? state.id() : null;
    }
}
