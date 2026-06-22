package com.winning.ihs.agentic.modules.session;

import com.winning.ihs.agentic.common.exception.AppException;
import com.winning.ihs.agentic.common.response.PageResponse;
import com.winning.ihs.agentic.modules.session.mapper.AgenticSessionMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Simplified session service for single-user local client.
 * Provides read/query/delete for management console.
 * Sessions are primarily managed by agt2java runtime.
 */
@Service("agenticSessionService")
@RequiredArgsConstructor
public class SessionService {

    private final AgenticSessionMapper sessionMapper;

    private static final String LOCAL_USER = "local-user";

    // ── Session status constants ──
    public static final int ACTIVE = 0;
    public static final int COMPLETED = 1;
    public static final int ARCHIVED = 2;

    // ── 1. list ──

    public PageResponse<Map<String, Object>> list(String keyword, Integer status, String directory,
                                                   String ownerType, int page, int size) {
        int safeSize = Math.max(size, 1);
        int safePage = Math.max(page, 1);
        int offset = (safePage - 1) * safeSize;
        int total = sessionMapper.countSessions(keyword, status, directory, ownerType);
        List<Map<String, Object>> content = sessionMapper.selectSessions(keyword, status, directory,
                ownerType, safeSize, offset);
        return PageResponse.of(content, total, safePage, safeSize);
    }

    /** Convenience alias for controller */
    public PageResponse<Map<String, Object>> listSessions(String keyword, Integer status, String directory,
                                                           String ownerType, int page, int size) {
        return list(keyword, status, directory, ownerType, page, size);
    }

    // ── 2. detail ──

    public Map<String, Object> detail(String sessionId) {
        Map<String, Object> session = sessionMapper.selectSessionById(sessionId);
        if (session == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Session not found: " + sessionId);
        }

        List<Map<String, Object>> recentMessages = sessionMapper.selectRecentMessages(sessionId, 20);
        Map<String, Object> enriched = new HashMap<>(session);
        enriched.put("recentMessages", recentMessages);
        return enriched;
    }

    /** Convenience alias for controller */
    public Map<String, Object> sessionDetail(String sessionId) {
        return detail(sessionId);
    }

    // ── 3. create ──

    @Transactional
    public Map<String, Object> create(String userId, String projectId, String directory, String title) {
        String effectiveUserId = (userId != null && !userId.isBlank()) ? userId : LOCAL_USER;
        String sessionId = "ses_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        String timestamp = String.valueOf(System.currentTimeMillis());

        Map<String, Object> payload = new HashMap<>();
        payload.put("id", sessionId);
        payload.put("userId", effectiveUserId);
        payload.put("projectId", projectId != null ? projectId : "local");
        payload.put("directory", directory != null ? directory : "/");
        payload.put("title", title != null ? title : "");
        payload.put("status", ACTIVE);
        payload.put("createdAt", timestamp);
        payload.put("updatedAt", timestamp);
        payload.put("data", "");

        sessionMapper.insertSession(payload);

        return sessionMapper.selectSessionById(sessionId);
    }

    /** Convenience alias for controller -- resolves directory from avatar/agent IDs */
    @Transactional
    public Map<String, Object> createSession(String title, Integer avatarInstanceId, Integer appAgentId) {
        String directory = resolveDirectory(avatarInstanceId, appAgentId);
        return create(LOCAL_USER, "local", directory, title);
    }

    // ── 4. update ──

    @Transactional
    public Map<String, Object> update(String sessionId, String title, Integer status) {
        Map<String, Object> existing = sessionMapper.selectSessionById(sessionId);
        if (existing == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Session not found: " + sessionId);
        }

        String timestamp = String.valueOf(System.currentTimeMillis());

        Map<String, Object> payload = new HashMap<>();
        payload.put("id", sessionId);
        payload.put("title", title != null ? title : existing.get("title"));
        payload.put("status", status != null ? status : existing.get("status"));
        payload.put("updatedAt", timestamp);

        sessionMapper.updateSession(payload);
        return sessionMapper.selectSessionById(sessionId);
    }

    /** Convenience alias for controller */
    @Transactional
    public Map<String, Object> updateSession(String sessionId, String title, Integer status) {
        return update(sessionId, title, status);
    }

    // ── 5. delete ──

    @Transactional
    public void delete(String sessionId) {
        Map<String, Object> existing = sessionMapper.selectSessionById(sessionId);
        if (existing == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Session not found: " + sessionId);
        }

        // Optional tables — may not exist in all deployments
        safeDelete(() -> sessionMapper.deleteInteracts(sessionId));
        safeDelete(() -> sessionMapper.deleteCompacts(sessionId));
        safeDelete(() -> sessionMapper.deleteShares(sessionId));

        // Core tables — must succeed
        sessionMapper.deleteTodos(sessionId);
        sessionMapper.deleteParts(sessionId);
        sessionMapper.deleteMessages(sessionId);
        sessionMapper.deleteSession(sessionId);
    }

    /** Convenience alias for controller */
    @Transactional
    public void deleteSession(String sessionId) {
        delete(sessionId);
    }

    // ── 6. options ──

    public Map<String, Object> options() {
        List<Map<String, Object>> statuses = sessionMapper.selectSessionStatuses();
        Map<String, Object> result = new HashMap<>();
        result.put("statuses", statuses);
        return result;
    }

    /** Convenience alias for controller */
    public Map<String, Object> sessionOptions() {
        return options();
    }

    // ── Bridge read-only queries (used by AgentrtSessionBridgeController) ──

    public Map<String, Object> bridgeSessionMeta(String sessionId) {
        return sessionMapper.selectSessionById(sessionId);
    }

    public List<Map<String, Object>> bridgeMessages(String sessionId) {
        return sessionMapper.selectBridgeMessages(sessionId);
    }

    public List<Map<String, Object>> bridgeTodos(String sessionId) {
        return sessionMapper.selectBridgeTodos(sessionId);
    }

    public List<Map<String, Object>> bridgeSessionStatus() {
        return sessionMapper.selectSessionStatuses();
    }

    // ── Helpers ──

    private String resolveDirectory(Integer avatarInstanceId, Integer appAgentId) {
        if (avatarInstanceId != null) {
            return "/avatar-" + avatarInstanceId + "/";
        }
        if (appAgentId != null) {
            return "/agent-" + appAgentId + "/";
        }
        return "/";
    }

    private void safeDelete(Runnable action) {
        try {
            action.run();
        } catch (Exception ignored) {
            // Optional table may not exist — swallow
        }
    }
}
