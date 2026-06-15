package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.base.service.SessionService;
import com.winning.ihs.agentrt.core.config.RestAuthConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 会话级 REST 认证 — 运行时内存快照（按 sessionId），供 Agent rest_* 工具使用。
 * <p>
 * 来源：Cookie/Header 入站（{@link #syncFromIngress}）或 demo {@link #login}。
 * 不写入 session.data；异步 prompt 依赖发消息前 Filter 已 sync 到本 cache。
 */
@Service
public class SessionRestAuthService {

    private static final Logger log = LoggerFactory.getLogger(SessionRestAuthService.class);

    public static volatile SessionRestAuthService INSTANCE;

    private final ConcurrentHashMap<String, SessionRestAuthContext> cache = new ConcurrentHashMap<>();

    public SessionRestAuthService() {
        INSTANCE = this;
    }

    public Map<String, String> login(String sessionId, Map<String, Object> body) throws Exception {
        if (sessionId == null || sessionId.isBlank()) {
            throw new IllegalArgumentException("sessionId is required");
        }
        if (!sessionExists(sessionId)) {
            throw new IllegalArgumentException("Session not found: " + sessionId);
        }

        SessionRestAuthContext ctx = copyContext(cache.get(sessionId));
        applyRequestFields(ctx, body);

        String injectedToken = readBearerTokenFromBody(body);
        if (injectedToken != null && !injectedToken.isBlank()) {
            applyInjectedToken(ctx, body, injectedToken);
            ctx.setAuthSource("login");
        } else {
            if (!ctx.hasLoginCredentials()) {
                throw new IllegalStateException("缺少登录凭据（loginUrl / username / password）或 bearerToken");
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
        }

        ctx.setLoggedInAt(System.currentTimeMillis());
        if (ctx.getAuthSource() == null || ctx.getAuthSource().isBlank()) {
            ctx.setAuthSource("login");
        }

        if (ctx.hasBearerToken()) {
            try {
                String employeeId = RestPortalUserClient.fetchEmployeeId(ctx.getLoginUrl(), ctx.getBearerToken());
                if (employeeId != null && !employeeId.isBlank()) {
                    ctx.setEmployeeId(employeeId);
                }
            } catch (Exception e) {
                log.debug("fetch employeeId skipped for session {}: {}", sessionId, e.getMessage());
            }
        }

        putContext(sessionId, ctx);
        log.info("Session REST auth ok: sessionId={} userCode={}", sessionId, ctx.getUserCode());
        return ctx.publicView();
    }

    /** 从 Cookie / Authorization 入站同步登录态（Winex 同源）。 */
    public boolean syncFromIngress(String sessionId, RestAuthIngressPayload payload) {
        if (sessionId == null || sessionId.isBlank() || payload == null || !payload.hasToken()) {
            return false;
        }
        if (!sessionExists(sessionId)) {
            return false;
        }
        SessionRestAuthContext ctx = copyContext(cache.get(sessionId));
        if (!needsIngressUpdate(ctx, payload)) {
            return false;
        }
        applyIngressPayload(ctx, payload);
        ctx.setAuthSource("ingress");
        ctx.setLoggedInAt(System.currentTimeMillis());
        putContext(sessionId, ctx);
        log.info("Session REST auth ingress sync: sessionId={} userCode={}", sessionId, ctx.getUserCode());
        return true;
    }

    private static boolean needsIngressUpdate(SessionRestAuthContext ctx, RestAuthIngressPayload payload) {
        String incoming = RestAuthProvider.normalizeBearer(payload.bearerToken());
        if (!incoming.equals(ctx.getBearerToken())) {
            return true;
        }
        if (payload.expireTimeEpochMs() != null
                && !payload.expireTimeEpochMs().equals(ctx.getExpireTimeEpochMs())) {
            return true;
        }
        if (nonBlank(payload.userCode()) && !payload.userCode().equals(ctx.getUserCode())) {
            return true;
        }
        if (nonBlank(payload.currentOrgId()) && !payload.currentOrgId().equals(ctx.getCurrentOrgId())) {
            return true;
        }
        if (nonBlank(payload.hospitalSoid()) && !payload.hospitalSoid().equals(ctx.getHospitalSoid())) {
            return true;
        }
        return !ctx.hasValidAuth();
    }

    private static void applyIngressPayload(SessionRestAuthContext ctx, RestAuthIngressPayload payload) {
        ctx.setBearerToken(payload.bearerToken());
        if (payload.expireTimeEpochMs() != null && payload.expireTimeEpochMs() > 0) {
            ctx.setExpireTimeEpochMs(payload.expireTimeEpochMs());
        } else {
            Long jwtExp = RestAuthJwtHelper.parseExpireEpochMs(payload.bearerToken());
            if (jwtExp != null) {
                ctx.setExpireTimeEpochMs(jwtExp);
            }
        }
        if (nonBlank(payload.userCode())) {
            ctx.setUserCode(payload.userCode());
        }
        if (nonBlank(payload.loginUrl())) {
            ctx.setLoginUrl(payload.loginUrl());
        }
        if (nonBlank(payload.currentOrgId())) {
            ctx.setCurrentOrgId(payload.currentOrgId());
        }
        if (nonBlank(payload.orgName())) {
            ctx.setOrgName(payload.orgName());
        }
        if (nonBlank(payload.hospitalSoid())) {
            ctx.setHospitalSoid(payload.hospitalSoid());
        }
        if (nonBlank(payload.hospitalAreaId())) {
            ctx.setHospitalAreaId(payload.hospitalAreaId());
        }
    }

    private static boolean nonBlank(String s) {
        return s != null && !s.isBlank();
    }

    private static void applyInjectedToken(SessionRestAuthContext ctx, Map<String, Object> body, String token) {
        ctx.setBearerToken(RestAuthProvider.normalizeBearer(token));
        Object expiresIn = body.get("expiresIn");
        if (expiresIn == null) {
            expiresIn = body.get("expires_in");
        }
        if (expiresIn instanceof Number n) {
            ctx.setExpireTimeEpochMs(RestAuthLoginClient.computeExpireTime(n.intValue()).toEpochMilli());
        } else {
            Object expireTime = body.get("expireTime");
            if (expireTime == null) {
                expireTime = body.get("expireTimeEpochMs");
            }
            if (expireTime instanceof Number n) {
                ctx.setExpireTimeEpochMs(n.longValue());
            }
        }
        Object userCode = body.get("userCode");
        if (userCode == null) {
            userCode = body.get("user_code");
        }
        if (userCode != null && !String.valueOf(userCode).isBlank()) {
            ctx.setUserCode(String.valueOf(userCode));
        } else if (ctx.getUsername() != null && !ctx.getUsername().isBlank()) {
            ctx.setUserCode(ctx.getUsername());
        }
    }

    private static String readBearerTokenFromBody(Map<String, Object> body) {
        if (body == null) {
            return null;
        }
        for (String key : new String[]{"bearerToken", "token", "access_token", "accessToken"}) {
            if (!body.containsKey(key)) {
                continue;
            }
            String value = String.valueOf(body.get(key));
            if (value != null && !value.isBlank() && !"null".equalsIgnoreCase(value)) {
                return value;
            }
        }
        return null;
    }

    public Map<String, String> status(String sessionId) {
        SessionRestAuthContext ctx = ensureFresh(sessionId);
        if (ctx == null || !ctx.hasValidAuth()) {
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
        SessionRestAuthContext ctx = ensureFresh(sessionId);
        return ctx != null && ctx.hasValidAuth();
    }

    public SessionRestAuthContext getContext(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return null;
        }
        SessionRestAuthContext cached = cache.get(sessionId);
        if (cached == null || !cached.hasBearerToken()) {
            return null;
        }
        return cached;
    }

    public SessionRestAuthContext ensureFresh(String sessionId) {
        SessionRestAuthContext ctx = getContext(sessionId);
        if (ctx == null) {
            return null;
        }
        if (!ctx.isTokenExpiring()) {
            return ctx;
        }
        if (ctx.isIngressAuth() && !ctx.hasLoginCredentials()) {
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
                    putContext(sessionId, ctx);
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

    /** REST 401 且刷新失败时清除内存 token，与 Winex「过期 = 未登录」一致 */
    public void invalidateAuth(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        evict(sessionId);
        log.info("Session REST auth invalidated: sessionId={}", sessionId);
    }

    private static final ConcurrentHashMap<String, Object> LOCKS = new ConcurrentHashMap<>();

    private static Object lockFor(String sessionId) {
        return LOCKS.computeIfAbsent(sessionId, k -> new Object());
    }

    private static boolean sessionExists(String sessionId) {
        return SessionService.INSTANCE.getById(sessionId) != null;
    }

    private static SessionRestAuthContext copyContext(SessionRestAuthContext existing) {
        if (existing == null) {
            return new SessionRestAuthContext();
        }
        SessionRestAuthContext copy = new SessionRestAuthContext();
        copy.setLoginUrl(existing.getLoginUrl());
        copy.setUsername(existing.getUsername());
        copy.setPassword(existing.getPassword());
        copy.setPlaintextCredentials(existing.isPlaintextCredentials());
        copy.setLoginTimeoutMs(existing.getLoginTimeoutMs());
        copy.setCurrentOrgId(existing.getCurrentOrgId());
        copy.setOrgName(existing.getOrgName());
        copy.setHospitalSoid(existing.getHospitalSoid());
        copy.setHospitalAreaId(existing.getHospitalAreaId());
        copy.setBearerToken(existing.getBearerToken());
        copy.setExpireTimeEpochMs(existing.getExpireTimeEpochMs());
        copy.setUserCode(existing.getUserCode());
        copy.setEmployeeId(existing.getEmployeeId());
        copy.setLoggedInAt(existing.getLoggedInAt());
        copy.setAuthSource(existing.getAuthSource());
        return copy;
    }

    private void putContext(String sessionId, SessionRestAuthContext ctx) {
        cache.put(sessionId, ctx);
    }

    /** 工作区同步到会话时写入运行时 cache（不经 sessionExists 校验） */
    public void putContextPublic(String sessionId, SessionRestAuthContext ctx) {
        if (sessionId == null || sessionId.isBlank() || ctx == null) {
            return;
        }
        putContext(sessionId, ctx);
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
