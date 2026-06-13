package com.winning.ihs.agentrt.rest.loader;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.base.model.Session;
import com.winning.ihs.agentrt.base.service.SessionService;
import com.winning.ihs.agentrt.base.store.SessionRowMapper;
import com.winning.ihs.agentrt.core.config.RestAuthConfig;
import com.winning.ihs.agentrt.core.project.Storage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 会话级 REST 认证 — 登录结果写入 session.data.restAuth，供 Agent rest_* 工具使用。
 * 每个 session 仅保留一份登录快照；刷新 token 时复用已存凭据。
 */
@Service
public class SessionRestAuthService {

    private static final Logger log = LoggerFactory.getLogger(SessionRestAuthService.class);
    private static final String DATA_KEY = "restAuth";
    private static final ObjectMapper JSON = SessionRowMapper.mapper();

    public static volatile SessionRestAuthService INSTANCE;

    private final ConcurrentHashMap<String, SessionRestAuthContext> cache = new ConcurrentHashMap<>();

    public SessionRestAuthService() {
        INSTANCE = this;
    }

    public Map<String, String> login(String sessionId, Map<String, Object> body) throws Exception {
        if (sessionId == null || sessionId.isBlank()) {
            throw new IllegalArgumentException("sessionId is required");
        }
        Session session = SessionService.INSTANCE.getById(sessionId);
        if (session == null) {
            throw new IllegalArgumentException("Session not found: " + sessionId);
        }

        SessionRestAuthContext ctx = loadFromSession(session);
        applyRequestFields(ctx, body);

        if (!ctx.hasLoginCredentials()) {
            throw new IllegalStateException("缺少登录凭据（loginUrl / username / password）");
        }

        RestAuthConfig auth = ctx.toRestAuthConfig();
        RestAuthLoginClient.LoginResult result = RestAuthLoginClient.login(auth);
        if (result.accessToken() == null || result.accessToken().isBlank()) {
            throw new IllegalStateException("登录未返回有效 Token");
        }

        ctx.setBearerToken(RestAuthProvider.normalizeBearer(result.accessToken()));
        Instant expire = RestAuthLoginClient.computeExpireTime(result.expiresIn());
        ctx.setExpireTimeEpochMs(expire.toEpochMilli());
        ctx.setUserCode(result.userCode() != null ? result.userCode() : ctx.getUsername());
        ctx.setLoggedInAt(System.currentTimeMillis());

        try {
            String employeeId = RestPortalUserClient.fetchEmployeeId(ctx.getLoginUrl(), ctx.getBearerToken());
            if (employeeId != null && !employeeId.isBlank()) {
                ctx.setEmployeeId(employeeId);
            }
        } catch (Exception e) {
            log.debug("fetch employeeId skipped for session {}: {}", sessionId, e.getMessage());
        }

        persist(sessionId, session, ctx);
        cache.put(sessionId, ctx);
        log.info("Session REST auth ok: sessionId={} userCode={}", sessionId, ctx.getUserCode());
        return ctx.publicView();
    }

    public Map<String, String> status(String sessionId) {
        SessionRestAuthContext ctx = getContext(sessionId);
        if (ctx == null || !ctx.hasBearerToken()) {
            Map<String, String> out = new LinkedHashMap<>();
            out.put("status", "logged_out");
            return out;
        }
        return ctx.publicView();
    }

    public boolean hasValidAuth(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return false;
        }
        SessionRestAuthContext ctx = getContext(sessionId);
        return ctx != null && ctx.hasBearerToken() && !ctx.isTokenExpiring();
    }

    public SessionRestAuthContext getContext(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return null;
        }
        SessionRestAuthContext cached = cache.get(sessionId);
        if (cached != null && cached.hasBearerToken()) {
            if (!cached.isTokenExpiring()) {
                return cached;
            }
        }
        Session session = SessionService.INSTANCE.getById(sessionId);
        if (session == null) {
            return null;
        }
        SessionRestAuthContext loaded = loadFromSession(session);
        if (!loaded.hasBearerToken()) {
            return null;
        }
        cache.put(sessionId, loaded);
        return loaded;
    }

    public SessionRestAuthContext ensureFresh(String sessionId) {
        SessionRestAuthContext ctx = getContext(sessionId);
        if (ctx == null) {
            return null;
        }
        if (!ctx.isTokenExpiring()) {
            return ctx;
        }
        if (!ctx.hasLoginCredentials()) {
            return ctx;
        }
        synchronized (lockFor(sessionId)) {
            ctx = getContext(sessionId);
            if (ctx == null || !ctx.isTokenExpiring()) {
                return ctx;
            }
            try {
                RestAuthLoginClient.LoginResult result = RestAuthLoginClient.login(ctx.toRestAuthConfig());
                if (result.accessToken() != null && !result.accessToken().isBlank()) {
                    ctx.setBearerToken(RestAuthProvider.normalizeBearer(result.accessToken()));
                    Instant expire = RestAuthLoginClient.computeExpireTime(result.expiresIn());
                    ctx.setExpireTimeEpochMs(expire.toEpochMilli());
                    if (result.userCode() != null && !result.userCode().isBlank()) {
                        ctx.setUserCode(result.userCode());
                    }
                    Session session = SessionService.INSTANCE.getById(sessionId);
                    if (session != null) {
                        persist(sessionId, session, ctx);
                    }
                    cache.put(sessionId, ctx);
                    log.info("Session REST token refreshed: sessionId={}", sessionId);
                }
            } catch (Exception e) {
                log.warn("Session REST token refresh failed sessionId={}: {}", sessionId, e.getMessage());
            }
            return ctx;
        }
    }

    public void evict(String sessionId) {
        if (sessionId != null) {
            cache.remove(sessionId);
        }
    }

    private static final ConcurrentHashMap<String, Object> LOCKS = new ConcurrentHashMap<>();

    private static Object lockFor(String sessionId) {
        return LOCKS.computeIfAbsent(sessionId, k -> new Object());
    }

    private void persist(String sessionId, Session session, SessionRestAuthContext ctx) throws Exception {
        Map<String, Object> data = readDataMap(session);
        data.put(DATA_KEY, JSON.convertValue(ctx, new TypeReference<LinkedHashMap<String, Object>>() {}));
        session.setData(JSON.writeValueAsString(data));
        if (Storage.isStandalone()) {
            Storage.write(new String[]{"session", session.getProjectId(), sessionId}, session);
        } else {
            session.setData(SessionRowMapper.sessionToDataJson(session));
            com.winning.ihs.agentrt.base.mapper.MapperHolder.INSTANCE.sessionMapper.update(session);
            if (Storage.shouldWriteSessionToDisk()) {
                Storage.write(new String[]{"session", session.getProjectId(), sessionId}, session);
            }
        }
    }

    private static SessionRestAuthContext loadFromSession(Session session) {
        SessionRestAuthContext ctx = new SessionRestAuthContext();
        try {
            Map<String, Object> data = readDataMap(session);
            Object raw = data.get(DATA_KEY);
            if (raw instanceof Map<?, ?> map) {
                ctx = JSON.convertValue(map, SessionRestAuthContext.class);
            }
        } catch (Exception e) {
            log.warn("Failed to parse restAuth for session {}: {}", session.getId(), e.getMessage());
        }
        return ctx;
    }

    private static Map<String, Object> readDataMap(Session session) throws Exception {
        if (session.getData() == null || session.getData().isBlank()) {
            return new LinkedHashMap<>();
        }
        return JSON.readValue(session.getData(), new TypeReference<LinkedHashMap<String, Object>>() {});
    }

    private static void applyRequestFields(SessionRestAuthContext ctx, Map<String, Object> body) {
        if (body == null) {
            return;
        }
        if (body.containsKey("loginUrl")) ctx.setLoginUrl(String.valueOf(body.get("loginUrl")));
        if (body.containsKey("username")) ctx.setUsername(String.valueOf(body.get("username")));
        if (body.containsKey("password")) ctx.setPassword(String.valueOf(body.get("password")));
        if (body.containsKey("currentOrgId")) ctx.setCurrentOrgId(String.valueOf(body.get("currentOrgId")));
        if (body.containsKey("orgName")) ctx.setOrgName(String.valueOf(body.get("orgName")));
        if (body.containsKey("hospitalSoid")) ctx.setHospitalSoid(String.valueOf(body.get("hospitalSoid")));
        if (body.containsKey("hospitalAreaId")) ctx.setHospitalAreaId(String.valueOf(body.get("hospitalAreaId")));
        if (body.containsKey("plaintextCredentials") && body.get("plaintextCredentials") instanceof Boolean b) {
            ctx.setPlaintextCredentials(b);
        } else {
            ctx.setPlaintextCredentials(true);
        }
        if (body.containsKey("loginTimeoutMs") && body.get("loginTimeoutMs") instanceof Number n) {
            ctx.setLoginTimeoutMs(n.intValue());
        }
    }
}
