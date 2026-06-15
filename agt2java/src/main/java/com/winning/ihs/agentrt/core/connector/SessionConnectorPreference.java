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

    public record SessionConnectorState(Set<String> disabledMcp, Set<String> disabledRest) {
        public SessionConnectorState {
            disabledMcp = disabledMcp != null ? Set.copyOf(disabledMcp) : Set.of();
            disabledRest = disabledRest != null ? Set.copyOf(disabledRest) : Set.of();
        }

        public static SessionConnectorState empty() {
            return new SessionConnectorState(Set.of(), Set.of());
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

    public static boolean isRestEnabled(String sessionId, String partitionCode) {
        if (partitionCode == null || partitionCode.isBlank()) {
            return true;
        }
        return !getState(sessionId).disabledRest().contains(partitionCode.trim());
    }

    public static SessionConnectorState setEnabled(String sessionId, String kind, String id, boolean enabled) {
        if (sessionId == null || sessionId.isBlank() || id == null || id.isBlank()) {
            return SessionConnectorState.empty();
        }
        String normalizedId = id.trim();
        SessionConnectorState current = getState(sessionId);
        Set<String> mcp = new LinkedHashSet<>(current.disabledMcp());
        Set<String> rest = new LinkedHashSet<>(current.disabledRest());
        if ("mcp".equalsIgnoreCase(kind)) {
            if (enabled) {
                mcp.remove(normalizedId);
            } else {
                mcp.add(normalizedId);
            }
        } else if ("rest".equalsIgnoreCase(kind)) {
            if (enabled) {
                rest.remove(normalizedId);
            } else {
                rest.add(normalizedId);
            }
        } else {
            return current;
        }
        SessionConnectorState next = new SessionConnectorState(mcp, rest);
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
        Set<String> rest = parseIdSet(map.get("disabledRest"));
        return new SessionConnectorState(mcp, rest);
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
            if (!state.disabledRest().isEmpty()) {
                connectors.put("disabledRest", new ArrayList<>(state.disabledRest()));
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
