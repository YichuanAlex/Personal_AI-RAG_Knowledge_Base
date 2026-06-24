package com.winning.ihs.agentrt.base.store;

import com.winning.ihs.agentrt.base.model.Session;
import com.winning.ihs.agentrt.base.service.SessionService;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 读写 {@code session.data} 中的群会商字段。
 *
 * <p>替代已废弃的独立落盘目录 {@code group_binding/}、{@code group_coordinator_auto_bind_opt_out/}。
 * DB 模式与 disk 模式共用同一条 {@code agentrt_session.data} JSON，无需新增表字段。
 *
 * <p>JSON 形状：
 * <pre>{@code
 * {
 *   "group": { "id": "stock-team", "active": true },
 *   "groupCoordinatorAutoBindOptOut": true
 * }
 * }</pre>
 *
 * <p>注意：{@code group.routing}（单条消息路由）不写入 session，仅存于内存 {@link com.winning.ihs.agentrt.chat.group.GroupSessionState}
 * 或 user message part metadata。
 */
public final class SessionGroupData {

    private static final String KEY_GROUP = "group";
    private static final String KEY_GROUP_ID = "id";
    private static final String KEY_GROUP_ACTIVE = "active";
    private static final String KEY_OPT_OUT = "groupCoordinatorAutoBindOptOut";

    private SessionGroupData() { }

    /** 会话当前绑定的群；{@code active=false} 或缺少 {@code id} 时视为未绑定。 */
    public record GroupState(String id, boolean active) { }

    public static GroupState readGroup(String sessionId) {
        Session session = load(sessionId);
        if (session == null) {
            return null;
        }
        Map<String, Object> data = SessionRowMapper.sessionDataMap(session.getData());
        Object rawGroup = data.get(KEY_GROUP);
        if (!(rawGroup instanceof Map<?, ?> groupMap)) {
            return null;
        }
        Object idVal = groupMap.get(KEY_GROUP_ID);
        String id = idVal instanceof String s && !s.isBlank() ? s.trim() : null;
        boolean active = Boolean.TRUE.equals(groupMap.get(KEY_GROUP_ACTIVE));
        if (id == null) {
            return null;
        }
        return new GroupState(id, active);
    }

    /**
     * 写入或清除群绑定。
     *
     * @param groupId {@code null} 表示清除 {@code data.group}
     * @param active  {@code true} = 群会商进行中；bind 阶段可为 {@code false}，由 {@code GSS.start} 置为 {@code true}
     */
    public static void writeGroup(String sessionId, String groupId, boolean active) {
        Session session = load(sessionId);
        if (session == null) {
            return;
        }
        Map<String, Object> data = SessionRowMapper.sessionDataMap(session.getData());
        if (groupId == null || groupId.isBlank()) {
            data.remove(KEY_GROUP);
        } else {
            Map<String, Object> group = new LinkedHashMap<>();
            group.put(KEY_GROUP_ID, groupId.trim());
            group.put(KEY_GROUP_ACTIVE, active);
            data.put(KEY_GROUP, group);
        }
        persist(session, data);
    }

    public static void writeCoordinatorAutoBindOptOut(String sessionId, boolean optOut) {
        Session session = load(sessionId);
        if (session == null) {
            return;
        }
        Map<String, Object> data = SessionRowMapper.sessionDataMap(session.getData());
        if (optOut) {
            data.put(KEY_OPT_OUT, true);
        } else {
            data.remove(KEY_OPT_OUT);
        }
        persist(session, data);
    }

    public static boolean isCoordinatorAutoBindOptOut(String sessionId) {
        Session session = load(sessionId);
        if (session == null) {
            return false;
        }
        Map<String, Object> data = SessionRowMapper.sessionDataMap(session.getData());
        return Boolean.TRUE.equals(data.get(KEY_OPT_OUT));
    }

    private static Session load(String sessionId) {
        if (sessionId == null || sessionId.isBlank() || SessionService.INSTANCE == null) {
            return null;
        }
        return SessionService.INSTANCE.getById(sessionId);
    }

    private static void persist(Session session, Map<String, Object> data) {
        if (SessionService.INSTANCE == null || session == null) {
            return;
        }
        session.setData(SessionRowMapper.sessionDataJson(data));
        SessionService.INSTANCE.updateData(session);
    }
}
