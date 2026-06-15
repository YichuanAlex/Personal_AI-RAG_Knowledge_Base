package com.winning.ihs.agentrt.tools.db;

import com.fasterxml.jackson.core.type.TypeReference;
import com.winning.ihs.agentrt.base.model.Session;
import com.winning.ihs.agentrt.base.service.SessionService;
import com.winning.ihs.agentrt.base.store.SessionRowMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 会话级 db_query 数据源偏好（内存缓存 + session.data 持久化） */
public final class DbSessionPreference {

    private static final Logger log = LoggerFactory.getLogger(DbSessionPreference.class);
    static final String SESSION_DATA_KEY = "datasource";

    private static final ConcurrentHashMap<String, String> cache = new ConcurrentHashMap<>();

    private DbSessionPreference() {}

    public static String getSelected(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return null;
        }
        String cached = cache.get(sessionId);
        if (cached != null) {
            return cached.isBlank() ? null : cached;
        }
        Session session = SessionService.INSTANCE != null ? SessionService.INSTANCE.getById(sessionId) : null;
        if (session == null || session.getData() == null || session.getData().isBlank()) {
            return null;
        }
        try {
            Map<String, Object> data = SessionRowMapper.mapper().readValue(
                    session.getData(), new TypeReference<LinkedHashMap<String, Object>>() {});
            Object value = data.get(SESSION_DATA_KEY);
            if (value instanceof String s && !s.isBlank()) {
                cache.put(sessionId, s.trim());
                return s.trim();
            }
        } catch (Exception e) {
            log.warn("Failed to read session datasource preference for {}: {}", sessionId, e.getMessage());
        }
        return null;
    }

    public static void setSelected(String sessionId, String datasourceName) {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        String normalized = datasourceName != null ? datasourceName.trim() : "";
        if (normalized.isBlank()) {
            cache.remove(sessionId);
        } else {
            cache.put(sessionId, normalized);
        }
        persist(sessionId, normalized.isBlank() ? null : normalized);
    }

    /** prompt 请求显式携带 datasource 时更新会话偏好 */
    public static void applyFromPrompt(String sessionId, String datasourceName) {
        if (datasourceName == null || datasourceName.isBlank()) {
            return;
        }
        setSelected(sessionId, datasourceName);
    }

    private static void persist(String sessionId, String datasourceName) {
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
            if (datasourceName == null || datasourceName.isBlank()) {
                data.remove(SESSION_DATA_KEY);
            } else {
                data.put(SESSION_DATA_KEY, datasourceName);
            }
            session.setData(SessionRowMapper.mapper().writeValueAsString(data));
            SessionService.INSTANCE.updateData(session);
        } catch (Exception e) {
            log.warn("Failed to persist session datasource preference for {}: {}", sessionId, e.getMessage());
        }
    }
}
