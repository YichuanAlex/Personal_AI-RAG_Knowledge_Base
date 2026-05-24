package com.winning.ihs.agentrt.core.interact;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.utils.AgentRtTime;
import com.winning.ihs.agentrt.base.mapper.MapperHolder;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.sql.*;
import java.util.*;

/**
 * PostgreSQL 实现的交互请求存储（cluster 模式）。
 * 表：agentrt_interact（已在 schema.sql 中定义）。
 * 对应 TS PgInteractStore.ts 1:1。
 */
public class PgInteractStore implements InteractStore {
    private static final Logger log = LoggerFactory.getLogger(PgInteractStore.class);
    private final ObjectMapper mapper = new ObjectMapper();

    @Override
    public void create(InteractRequest req) {
        String sql = """
            INSERT INTO agentrt_interact
            (request_id, session_id, type, surface_id, payload, tool_context,
             status, created_at, timeout_at)
            VALUES (?, ?, ?, ?, ?::jsonb, ?::jsonb, ?, ?, ?)
            """;
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, req.getRequestID());
            ps.setString(2, req.getSessionID());
            ps.setString(3, req.getType());
            ps.setString(4, req.getSurfaceId());
            ps.setString(5, mapper.writeValueAsString(req.getPayload()));
            ps.setString(6, req.getToolContext() != null ? mapper.writeValueAsString(req.getToolContext()) : null);
            ps.setString(7, req.getStatus());
            ps.setString(8, AgentRtTime.format(req.getCreatedAt()));
            if (req.getTimeoutAt() != null) ps.setString(9, AgentRtTime.format(req.getTimeoutAt()));
            else ps.setNull(9, Types.CHAR);
            ps.executeUpdate();
        } catch (Exception e) {
            log.error("create interaction failed", Map.of("requestID", req.getRequestID(), "error", e.getMessage()));
        }
    }

    @Override
    public boolean update(String requestID, String status, Map<String, Object> replyData, Long repliedAt) {
        String sql = """
            UPDATE agentrt_interact
            SET status = ?, reply_data = ?::jsonb, replied_at = ?
            WHERE request_id = ? AND status = 'pending'
            """;
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, status);
            ps.setString(2, replyData != null ? mapper.writeValueAsString(replyData) : null);
            if (repliedAt != null) ps.setString(3, AgentRtTime.format(repliedAt));
            else ps.setNull(3, Types.CHAR);
            ps.setString(4, requestID);
            return ps.executeUpdate() > 0;
        } catch (Exception e) {
            log.error("update interaction failed", Map.of("requestID", requestID, "error", e.getMessage()));
            return false;
        }
    }

    @Override
    public InteractRequest get(String requestID) {
        String sql = "SELECT * FROM agentrt_interact WHERE request_id = ?";
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, requestID);
            ResultSet rs = ps.executeQuery();
            if (rs.next()) return mapRow(rs);
        } catch (Exception e) {
            log.error("get interaction failed", Map.of("requestID", requestID, "error", e.getMessage()));
        }
        return null;
    }

    @Override
    public List<InteractRequest> listBySession(String sessionID) {
        String sql = "SELECT * FROM agentrt_interact WHERE session_id = ? AND status = 'pending' ORDER BY created_at";
        List<InteractRequest> results = new ArrayList<>();
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, sessionID);
            ResultSet rs = ps.executeQuery();
            while (rs.next()) results.add(mapRow(rs));
        } catch (Exception e) {
            log.error("listBySession failed", Map.of("sessionID", sessionID, "error", e.getMessage()));
        }
        return results;
    }

    @Override
    public List<InteractRequest> listPending() {
        String sql = "SELECT * FROM agentrt_interact WHERE status = 'pending' ORDER BY created_at";
        List<InteractRequest> results = new ArrayList<>();
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) results.add(mapRow(rs));
        } catch (Exception e) {
            log.error("listPending failed", Map.of("error", e.getMessage()));
        }
        return results;
    }

    @Override
    public void remove(String requestID) {
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement("DELETE FROM agentrt_interact WHERE request_id = ?")) {
            ps.setString(1, requestID);
            ps.executeUpdate();
        } catch (Exception e) {
            log.error("remove interaction failed", Map.of("requestID", requestID, "error", e.getMessage()));
        }
    }

    private InteractRequest mapRow(ResultSet rs) throws SQLException {
        InteractRequest req = new InteractRequest();
        req.setRequestID(rs.getString("request_id"));
        req.setSessionID(rs.getString("session_id"));
        req.setType(rs.getString("type"));
        req.setSurfaceId(rs.getString("surface_id"));
        try {
            String payloadStr = rs.getString("payload");
            if (payloadStr != null) req.setPayload(mapper.readValue(payloadStr, Map.class));
            String ctxStr = rs.getString("tool_context");
            if (ctxStr != null) req.setToolContext(mapper.readValue(ctxStr, InteractRequest.ToolContext.class));
            String replyStr = rs.getString("reply_data");
            if (replyStr != null) req.setReplyData(mapper.readValue(replyStr, Map.class));
        } catch (JsonProcessingException e) {
            log.error("JSON parse error", Map.of("error", e.getMessage()));
        }
        req.setStatus(rs.getString("status"));
        req.setCreatedAt(AgentRtTime.parse(rs.getString("created_at")));
        String timeoutAt = rs.getString("timeout_at");
        if (timeoutAt != null) req.setTimeoutAt(AgentRtTime.parse(timeoutAt));
        String repliedAt = rs.getString("replied_at");
        if (repliedAt != null) req.setRepliedAt(AgentRtTime.parse(repliedAt));
        return req;
    }

    private Connection getConnection() throws SQLException {
        return MapperHolder.INSTANCE.getDataSource().getConnection();
    }
}