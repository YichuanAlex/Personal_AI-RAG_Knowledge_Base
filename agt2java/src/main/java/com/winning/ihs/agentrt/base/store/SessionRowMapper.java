package com.winning.ihs.agentrt.base.store;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.model.Session;
import com.winning.ihs.agentrt.base.utils.AgentRtTime;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Message / Part 行 ↔ 领域对象 — 对齐 TS {@code SessionRowMapper.ts}（data JSON 列）。
 */
public final class SessionRowMapper {

    private static final ObjectMapper JSON = new ObjectMapper()
            .setSerializationInclusion(JsonInclude.Include.NON_NULL)
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
            .configure(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS, false);

    private SessionRowMapper() {
    }

    public static ObjectMapper mapper() {
        return JSON;
    }

    public static Map<String, Object> sessionDataMap(String dataJson) {
        if (dataJson == null || dataJson.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            return JSON.readValue(dataJson, new TypeReference<LinkedHashMap<String, Object>>() {});
        } catch (Exception e) {
            throw new IllegalStateException("sessionDataMap failed", e);
        }
    }

    public static String sessionDataJson(Map<String, Object> map) {
        try {
            return JSON.writeValueAsString(map != null ? map : new LinkedHashMap<>());
        } catch (Exception e) {
            throw new IllegalStateException("sessionDataJson failed", e);
        }
    }

    /** MessageV2.Info → data 列（不含 id / sessionID）。 */
    public static String messageInfoToDataJson(MessageInfo info) {
        normalizeMessageInfo(info);
        try {
            Map<String, Object> map = JSON.convertValue(info, new TypeReference<LinkedHashMap<String, Object>>() {});
            map.remove("id");
            map.remove("sessionId");
            map.remove("sessionID");
            map.remove("data");
            return JSON.writeValueAsString(map);
        } catch (Exception e) {
            throw new IllegalStateException("messageInfoToDataJson failed", e);
        }
    }

    public static MessageInfo messageRowToInfo(String id, String sessionId, String createdAtCol, String dataJson) {
        try {
            Map<String, Object> data = dataJson != null && !dataJson.isBlank()
                    ? JSON.readValue(dataJson, new TypeReference<LinkedHashMap<String, Object>>() {})
                    : new LinkedHashMap<>();
            MessageInfo info = JSON.convertValue(data, MessageInfo.class);
            info.setId(id);
            info.setSessionId(sessionId);
            if (info.getCreatedAt() == null) {
                info.setCreatedAt(AgentRtTime.parse(createdAtCol));
            }
            return info;
        } catch (Exception e) {
            throw new IllegalStateException("messageRowToInfo failed id=" + id, e);
        }
    }

    /** MessageV2.Part → data 列（不含 id / sessionID / messageID）。 */
    public static String partToDataJson(MessagePart part) {
        try {
            Map<String, Object> map = JSON.convertValue(part, new TypeReference<LinkedHashMap<String, Object>>() {});
            map.remove("id");
            map.remove("sessionID");
            map.remove("messageID");
            map.remove("data");
            map.remove("rowCreatedAt");
            map.remove("rowUpdatedAt");
            return JSON.writeValueAsString(map);
        } catch (Exception e) {
            throw new IllegalStateException("partToDataJson failed", e);
        }
    }

    public static MessagePart partRowToPart(String id, String messageId, String sessionId, String dataJson) {
        try {
            Map<String, Object> data = dataJson != null && !dataJson.isBlank()
                    ? JSON.readValue(dataJson, new TypeReference<LinkedHashMap<String, Object>>() {})
                    : new LinkedHashMap<>();
            MessagePart part = JSON.convertValue(data, MessagePart.class);
            part.setId(id);
            part.setMessageID(messageId);
            part.setSessionID(sessionId);
            return part;
        } catch (Exception e) {
            throw new IllegalStateException("partRowToPart failed id=" + id, e);
        }
    }

    /** Session.Info 扩展字段 → data 列。 */
    public static String sessionToDataJson(Session session) {
        try {
            if (session.getData() != null && !session.getData().isBlank()) {
                Map<String, Object> map = JSON.readValue(session.getData(), new TypeReference<LinkedHashMap<String, Object>>() {});
                upsertSessionDefaults(session, map);
                return JSON.writeValueAsString(map);
            }
            Map<String, Object> map = new LinkedHashMap<>();
            upsertSessionDefaults(session, map);
            return JSON.writeValueAsString(map);
        } catch (Exception e) {
            throw new IllegalStateException("sessionToDataJson failed", e);
        }
    }

    public static void applySessionData(Session session, String dataJson) {
        if (dataJson == null || dataJson.isBlank()) {
            return;
        }
        try {
            Map<String, Object> data = sessionDataMap(dataJson);
            Object parent = data.get("parentID");
            if (parent == null) {
                parent = data.get("parentId");
            }
            if (parent != null) {
                session.setParentId(String.valueOf(parent));
            }
            session.setData(dataJson);
        } catch (Exception e) {
            throw new IllegalStateException("applySessionData failed", e);
        }
    }

    private static void upsertSessionDefaults(Session session, Map<String, Object> map) {
        if (session.getParentId() != null && !session.getParentId().isBlank()) {
            map.put("parentID", session.getParentId());
        } else {
            map.remove("parentID");
            map.remove("parentId");
        }
        map.putIfAbsent("slug", defaultSessionSlug(session.getId()));
        map.putIfAbsent("version", "0.1.0-SNAPSHOT");
    }

    private static String defaultSessionSlug(String sessionId) {
        String raw = (sessionId == null || sessionId.isBlank())
                ? "session-" + Long.toString(System.currentTimeMillis(), 36)
                : sessionId;
        String slug = raw.toLowerCase().replaceAll("[^a-z0-9-]+", "-");
        slug = slug.replaceAll("-{2,}", "-").replaceAll("^-|-$", "");
        return slug.isBlank() ? "session" : slug;
    }

    private static void normalizeMessageInfo(MessageInfo info) {
        if (info == null) {
            return;
        }
        if ((info.getModel() == null || info.getModel().isBlank())
                && info.getModelID() != null && !info.getModelID().isBlank()) {
            info.setModel(info.getModelID());
        }
        if ((info.getModelID() == null || info.getModelID().isBlank())
                && info.getModel() != null && !info.getModel().isBlank()) {
            info.setModelID(info.getModel());
        }
    }
}
