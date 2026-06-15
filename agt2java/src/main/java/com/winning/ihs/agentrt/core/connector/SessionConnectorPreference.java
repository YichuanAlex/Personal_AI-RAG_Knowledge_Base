package com.winning.ihs.agentrt.core.connector;

import com.fasterxml.jackson.core.type.TypeReference;
import com.winning.ihs.agentrt.base.model.Session;
import com.winning.ihs.agentrt.base.service.SessionService;
import com.winning.ihs.agentrt.base.store.SessionRowMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** 会话级连接器启用偏好（内存缓存 + session.data 持久化） */
public final class SessionConnectorPreference {

    private static final Logger log = LoggerFactory.getLogger(SessionConnectorPreference.class);
    static final String SESSION_DATA_KEY = "connectors";

    private static final ConcurrentHashMap<String, SessionConnectorState> cache = new ConcurrentHashMap<>();

    private SessionConnectorPreference() {}

    public record SessionConnectorState(Set<String> disabledMcp, String activeRestConnectorId) {
        public SessionConnectorState {
            disabledMcp = disabledMcp != null ? Set.copyOf(disabledMcp) : Set.of();
            activeRestConnectorId = activeRestConnectorId != null ? activeRestConnectorId.trim() : "";
        }

        public static SessionConnectorState empty() {
            return new SessionConnectorState(Set.of(), "");
        }

        public boolean hasActiveRestConnector() {
            return activeRestConnectorId != null && !activeRestConnectorId.isBlank();
        }
    }

    public static SessionConnectorState getState(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return SessionConnectorState.empty();
        }
        SessionConnectorState cached = cache.get(sessionId);
        if (cached != null) {
            return cached;
        }
        Session session = SessionService.INSTANCE != null ? SessionService.INSTANCE.getById(sessionId) : null;
        if (session == null || session.getData() == null || session.getData().isBlank()) {
            SessionConnectorState empty = SessionConnectorState.empty();
            cache.put(sessionId, empty);
            return empty;
        }
        try {
            Map<String, Object> data = SessionRowMapper.mapper().readValue(
                    session.getData(), new TypeReference<LinkedHashMap<String, Object>>() {});
            Object raw = data.get(SESSION_DATA_KEY);
            SessionConnectorState state = parseState(raw);
            cache.put(sessionId, state);
            return state;
        } catch (Exception e) {
            log.warn("Failed to read session connector preference for {}: {}", sessionId, e.getMessage());
            SessionConnectorState empty = SessionConnectorState.empty();
            cache.put(sessionId, empty);
            return empty;
        }
    }

    public static boolean isMcpEnabled(String sessionId, String serverName) {
        if (serverName == null || serverName.isBlank()) {
            return true;
        }
        return !getState(sessionId).disabledMcp().contains(serverName.trim());
    }

    public static boolean isRestConnectorActive(String sessionId) {
        WorkspaceRestService ws = WorkspaceRestService.INSTANCE;
        if (ws != null && ws.hasActiveConnector(WorkspaceRestService.currentWorkspaceKey())) {
            return true;
        }
        return getState(sessionId).hasActiveRestConnector();
    }

    public static String getActiveRestConnectorId(String sessionId) {
        WorkspaceRestService ws = WorkspaceRestService.INSTANCE;
        if (ws != null) {
            String workspaceId = ws.getActiveConnectorId(WorkspaceRestService.currentWorkspaceKey());
            if (workspaceId != null && !workspaceId.isBlank()) {
                return workspaceId;
            }
        }
        return getState(sessionId).activeRestConnectorId();
    }

    /** 工作区 REST 选中态同步到会话运行时（不写 session.data） */
    public static void setRestConnectorFromWorkspace(String sessionId, String connectorId) {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        SessionConnectorState current = getState(sessionId);
        SessionConnectorState next = new SessionConnectorState(current.disabledMcp(), connectorId != null ? connectorId : "");
        cache.put(sessionId, next);
    }

    public static boolean isRestConnectorSelected(String sessionId, String connectorId) {
        if (connectorId == null || connectorId.isBlank()) {
            return false;
        }
        return connectorId.trim().equals(getActiveRestConnectorId(sessionId));
    }

    public static SessionConnectorState setEnabled(String sessionId, String kind, String id, boolean enabled) {
        if (sessionId == null || sessionId.isBlank() || id == null || id.isBlank()) {
            return SessionConnectorState.empty();
        }
        String normalizedId = id.trim();
        SessionConnectorState current = getState(sessionId);
        Set<String> mcp = new LinkedHashSet<>(current.disabledMcp());
        String activeRest = current.activeRestConnectorId();
        if ("mcp".equalsIgnoreCase(kind)) {
            if (enabled) {
                mcp.remove(normalizedId);
            } else {
                mcp.add(normalizedId);
            }
        } else if ("rest".equalsIgnoreCase(kind)) {
            throw new IllegalArgumentException("REST 连接器请使用 PATCH /workspace/connector");
        } else {
            return current;
        }
        SessionConnectorState next = new SessionConnectorState(mcp, activeRest);
        cache.put(sessionId, next);
        persist(sessionId, next);
        return next;
    }

    @SuppressWarnings("unchecked")
    private static SessionConnectorState parseState(Object raw) {
        if (!(raw instanceof Map<?, ?> map)) {
            return SessionConnectorState.empty();
        }
        Set<String> mcp = parseIdSet(map.get("disabledMcp"));
        String activeRest = "";
        Object activeObj = map.get("activeRestConnectorId");
        if (activeObj == null) {
            activeObj = map.get("activeRest");
        }
        if (activeObj != null) {
            activeRest = String.valueOf(activeObj).trim();
        }
        return new SessionConnectorState(mcp, activeRest);
    }

    private static Set<String> parseIdSet(Object raw) {
        if (!(raw instanceof Iterable<?> iterable)) {
            return Set.of();
        }
        Set<String> out = new LinkedHashSet<>();
        for (Object item : iterable) {
            if (item == null) {
                continue;
            }
            String value = String.valueOf(item).trim();
            if (!value.isBlank()) {
                out.add(value);
            }
        }
        return out;
    }

    private static void persist(String sessionId, SessionConnectorState state) {
        if (SessionService.INSTANCE == null) {
            return;
        }
        Session session = SessionService.INSTANCE.getById(sessionId);
        if (session == null) {
            return;
        }
        try {
            Map<String, Object> data = new LinkedHashMap<>();
            if (session.getData() != null && !session.getData().isBlank()) {
                data.putAll(SessionRowMapper.mapper().readValue(
                        session.getData(), new TypeReference<LinkedHashMap<String, Object>>() {}));
            }
            Map<String, Object> connectors = new LinkedHashMap<>();
            if (!state.disabledMcp().isEmpty()) {
                connectors.put("disabledMcp", new ArrayList<>(state.disabledMcp()));
            }
            if (state.hasActiveRestConnector()) {
                connectors.put("activeRestConnectorId", state.activeRestConnectorId());
            }
            if (connectors.isEmpty()) {
                data.remove(SESSION_DATA_KEY);
            } else {
                data.put(SESSION_DATA_KEY, connectors);
            }
            session.setData(SessionRowMapper.mapper().writeValueAsString(data));
            SessionService.INSTANCE.updateData(session);
        } catch (Exception e) {
            log.warn("Failed to persist session connector preference for {}: {}", sessionId, e.getMessage());
        }
    }
}
