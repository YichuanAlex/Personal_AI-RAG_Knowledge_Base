package com.winning.ihs.agentrt.core.connector;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.config.RestAuthConfig;
import com.winning.ihs.agentrt.rest.loader.RestAuthLoginClient;
import com.winning.ihs.agentrt.rest.loader.RestPortalUserClient;
import com.winning.ihs.agentrt.rest.loader.SessionRestAuthContext;
import com.winning.ihs.agentrt.rest.loader.SessionRestAuthService;
import com.winning.ihs.agentrt.rest.model.RestConnectorProfile;
import com.winning.ihs.agentrt.rest.loader.RestConnectorCatalog;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 工作区级 REST 连接器与认证 — 按 directory + userId 隔离，新会话继承。
 */
@Service
public class WorkspaceRestService {

    private static final Logger log = LoggerFactory.getLogger(WorkspaceRestService.class);

    public static volatile WorkspaceRestService INSTANCE;

    private final ConcurrentHashMap<String, String> activeConnectorByWorkspace = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, SessionRestAuthContext> authByWorkspace = new ConcurrentHashMap<>();

    public WorkspaceRestService() {
        INSTANCE = this;
    }

    public static String workspaceKey(String directory, String userId) {
        String dir = directory != null ? directory.trim() : "";
        String uid = userId != null && !userId.isBlank() ? userId.trim() : "usr_default";
        return dir + "|" + uid;
    }

    public static String currentWorkspaceKey() {
        return workspaceKey(RequestCtx.sessionDirectory(), RequestCtx.currentUserId());
    }

    public String getActiveConnectorId(String workspaceKey) {
        if (workspaceKey == null || workspaceKey.isBlank()) {
            return "";
        }
        return activeConnectorByWorkspace.getOrDefault(workspaceKey, "");
    }

    public boolean hasActiveConnector(String workspaceKey) {
        String id = getActiveConnectorId(workspaceKey);
        return id != null && !id.isBlank();
    }

    public void setActiveConnector(String workspaceKey, String connectorId) {
        if (workspaceKey == null || workspaceKey.isBlank()) {
            return;
        }
        if (connectorId == null || connectorId.isBlank()) {
            activeConnectorByWorkspace.remove(workspaceKey);
        } else {
            activeConnectorByWorkspace.put(workspaceKey, connectorId.trim());
        }
    }

    public SessionRestAuthContext getAuthContext(String workspaceKey) {
        if (workspaceKey == null || workspaceKey.isBlank()) {
            return null;
        }
        SessionRestAuthContext ctx = authByWorkspace.get(workspaceKey);
        if (ctx == null || !ctx.hasBearerToken()) {
            return null;
        }
        return ctx;
    }

    public boolean hasValidAuth(String workspaceKey) {
        SessionRestAuthContext ctx = getAuthContext(workspaceKey);
        return ctx != null && ctx.hasValidAuth();
    }

    public Map<String, String> status(String workspaceKey) {
        SessionRestAuthContext ctx = getAuthContext(workspaceKey);
        if (ctx == null || !ctx.hasValidAuth()) {
            Map<String, String> out = new LinkedHashMap<>();
            out.put("status", "logged_out");
            String active = getActiveConnectorId(workspaceKey);
            if (!active.isBlank()) {
                out.put("activeRestConnectorId", active);
            }
            return out;
        }
        Map<String, String> view = ctx.publicView();
        String active = getActiveConnectorId(workspaceKey);
        if (!active.isBlank()) {
            view.put("activeRestConnectorId", active);
        }
        return view;
    }

    public Map<String, String> login(String workspaceKey, Map<String, Object> body) throws Exception {
        if (workspaceKey == null || workspaceKey.isBlank()) {
            throw new IllegalArgumentException("workspaceKey is required");
        }
        SessionRestAuthContext ctx = copyContext(authByWorkspace.get(workspaceKey));
        performLogin(ctx, body);
        authByWorkspace.put(workspaceKey, ctx);
        Object connectorId = body != null ? body.get("connectorId") : null;
        if (connectorId != null && !String.valueOf(connectorId).isBlank()) {
            setActiveConnector(workspaceKey, String.valueOf(connectorId));
        }
        log.info("Workspace REST auth ok: workspaceKey={} userCode={}", workspaceKey, ctx.getUserCode());
        return status(workspaceKey);
    }

    public void clearAuth(String workspaceKey) {
        if (workspaceKey != null) {
            authByWorkspace.remove(workspaceKey);
        }
    }

    /** 将工作区 REST 态同步到会话 runtime（新会话继承 / prompt 前） */
    public void syncToSession(String workspaceKey, String sessionId) {
        if (workspaceKey == null || workspaceKey.isBlank()
                || sessionId == null || sessionId.isBlank()
                || SessionRestAuthService.INSTANCE == null) {
            return;
        }
        SessionRestAuthContext workspaceCtx = getAuthContext(workspaceKey);
        if (workspaceCtx == null || !workspaceCtx.hasValidAuth()) {
            return;
        }
        SessionRestAuthContext sessionCtx = copyContext(workspaceCtx);
        putSessionContext(sessionId, sessionCtx);
        String activeId = getActiveConnectorId(workspaceKey);
        if (!activeId.isBlank()) {
            SessionConnectorPreference.setRestConnectorFromWorkspace(sessionId, activeId);
        }
    }

    public void syncCurrentWorkspaceToSession(String sessionId) {
        syncToSession(currentWorkspaceKey(), sessionId);
    }

    private static void putSessionContext(String sessionId, SessionRestAuthContext ctx) {
        SessionRestAuthService svc = SessionRestAuthService.INSTANCE;
        if (svc == null) {
            return;
        }
        svc.putContextPublic(sessionId, ctx);
    }

    static void performLogin(SessionRestAuthContext ctx, Map<String, Object> body) throws Exception {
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
            ctx.setBearerToken(normalizeBearer(result.accessToken()));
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
                log.debug("fetch employeeId skipped: {}", e.getMessage());
            }
        }
    }

    public Map<String, Object> setRestConnectorEnabled(String workspaceKey, String connectorId, boolean enabled) {
        if (enabled) {
            if (RestConnectorCatalog.INSTANCE != null) {
                RestConnectorProfile profile = RestConnectorCatalog.INSTANCE.findById(connectorId).orElse(null);
                if (profile == null) {
                    throw new IllegalArgumentException("REST connector not found: " + connectorId);
                }
            }
            setActiveConnector(workspaceKey, connectorId);
        } else if (connectorId.equals(getActiveConnectorId(workspaceKey))) {
            setActiveConnector(workspaceKey, null);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("activeRestConnectorId", getActiveConnectorId(workspaceKey));
        out.put("sessionEnabled", enabled && connectorId.equals(getActiveConnectorId(workspaceKey)));
        return out;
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

    private static void applyInjectedToken(SessionRestAuthContext ctx, Map<String, Object> body, String token) {
        ctx.setBearerToken(normalizeBearer(token));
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
        } else if (body.containsKey("loginTimeoutMs")) {
            try {
                ctx.setLoginTimeoutMs(Integer.parseInt(String.valueOf(body.get("loginTimeoutMs")).trim()));
            } catch (NumberFormatException ignored) {
                /* keep default */
            }
        }
    }

    private static String normalizeBearer(String tokenValue) {
        if (tokenValue == null || tokenValue.isBlank()) {
            return "";
        }
        String trimmed = tokenValue.trim();
        if (trimmed.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return trimmed;
        }
        return "Bearer " + trimmed;
    }
}
