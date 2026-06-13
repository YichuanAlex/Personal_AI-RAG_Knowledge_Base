package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.RestAuthConfig;
import com.winning.ihs.agentrt.core.config.RestConfig;
import com.winning.ihs.agentrt.core.shedule.TokenRefreshScheduler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Rest 鉴权提供者 — 对齐 MDT LoginService/TokenManager。
 * 启动时可选调用 confusion_login；登录失败不阻断后续无 Token 调用。
 */
@Service
public class RestAuthProvider {

    private static final Logger log = LoggerFactory.getLogger(RestAuthProvider.class);

    public static volatile RestAuthProvider INSTANCE;

    private volatile String bearerToken = "";
    private volatile Instant expireTime;
    private volatile String lastFailureReason = null;
    private volatile String lastUserCode = null;

    public RestAuthProvider() {
        INSTANCE = this;
    }

    /** 调用前检查 token 是否即将过期 */
    public void ensureFresh() {
        if (!isEnabled()) {
            return;
        }
        if (hasBearerToken() && !isTokenExpiring()) {
            return;
        }
        refresh(true);
    }

    public synchronized void refresh(boolean forceLogin) {
        RestAuthConfig auth = authConfig();
        if (!auth.isEnabled()) {
            bearerToken = "";
            expireTime = null;
            cancelScheduledRefresh();
            return;
        }
        if (auth.hasStaticToken()) {
            bearerToken = normalizeBearer(auth.getToken());
            expireTime = null;
            cancelScheduledRefresh();
            log.info("Rest auth: using static token from config");
            return;
        }
        if (!forceLogin && hasBearerToken() && !isTokenExpiring()) {
            return;
        }
        if (!auth.isAutoLogin() || !auth.hasLoginCredentials()) {
            return;
        }
        try {
            RestAuthLoginClient.LoginResult result = RestAuthLoginClient.login(auth);
            if (result != null && result.accessToken() != null && !result.accessToken().isBlank()) {
                bearerToken = normalizeBearer(result.accessToken());
                expireTime = RestAuthLoginClient.computeExpireTime(result.expiresIn());
                lastFailureReason = null;
                lastUserCode = result.userCode();
                notifyLoginSuccess(expireTime);
                log.info("Rest auth: confusion_login ok, userCode={}, nextRefresh={}", result.userCode(), expireTime);
            } else {
                log.warn("Rest auth: confusion_login returned no access_token; clearing stale token");
                bearerToken = "";
                lastFailureReason = "登录未返回有效 Token";
                notifyLoginFailure();
            }
        } catch (Exception e) {
            log.warn("Rest auth: confusion_login failed ({}); clearing stale token", e.getMessage());
            bearerToken = "";
            lastFailureReason = e.getMessage();
            notifyLoginFailure();
        }
    }

    public boolean isEnabled() {
        return authConfig().isEnabled();
    }

    public boolean hasBearerToken() {
        return bearerToken != null && !bearerToken.isBlank();
    }

    public String getLastFailureReason() {
        return lastFailureReason;
    }

    public String getLastUserCode() {
        return lastUserCode;
    }

    public Instant getExpireTime() {
        return expireTime;
    }

    public String authorizationHeader() {
        ensureFresh();
        return hasBearerToken() ? bearerToken : null;
    }

    public Map<String, String> defaultHeaders() {
        Map<String, String> headers = new LinkedHashMap<>();
        RestConfig cfg = AgentRTProp.INSTANCE.getRest();
        if (cfg.getDefaultHeaders() != null) {
            cfg.getDefaultHeaders().forEach((k, v) -> {
                if (k != null && !k.isBlank() && v != null) {
                    headers.put(k, v);
                }
            });
        }
        return headers;
    }

    static Map<String, String> mergeHeaders(Map<String, String> defaults, String authorization,
                                            Map<String, String> requestHeaders) {
        Map<String, String> merged = new LinkedHashMap<>();
        if (defaults != null) {
            merged.putAll(defaults);
        }
        if (authorization != null && !authorization.isBlank()) {
            merged.putIfAbsent("Authorization", authorization);
        }
        if (requestHeaders != null) {
            merged.putAll(requestHeaders);
        }
        return merged;
    }

    static String normalizeBearer(String tokenValue) {
        if (tokenValue == null || tokenValue.isBlank()) {
            return "";
        }
        String trimmed = tokenValue.trim();
        if (trimmed.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return "Bearer " + trimmed.substring(7).trim();
        }
        return "Bearer " + trimmed;
    }

    private boolean isTokenExpiring() {
        return expireTime != null && Instant.now().isAfter(expireTime);
    }

    private static void cancelScheduledRefresh() {
        if (TokenRefreshScheduler.INSTANCE != null) {
            TokenRefreshScheduler.INSTANCE.cancel();
        }
    }

    private static void notifyLoginSuccess(Instant expireTime) {
        if (TokenRefreshScheduler.INSTANCE != null) {
            TokenRefreshScheduler.INSTANCE.onLoginSuccess(expireTime);
        }
    }

    private static void notifyLoginFailure() {
        if (TokenRefreshScheduler.INSTANCE != null) {
            TokenRefreshScheduler.INSTANCE.onLoginFailure();
        }
    }

    /**
     * 按服务端 expires_in 计算本地刷新时刻。
     * 测试环境常返回 ~60s 短 token，不可再按 24h 缓存（否则约 1 分钟后全量 401）。
     */
    static Instant computeExpireTime(Integer expiresInSeconds) {
        if (expiresInSeconds == null || expiresInSeconds <= 0) {
            return Instant.now().plus(Duration.ofHours(24));
        }
        if (expiresInSeconds > 86400) {
            return Instant.now().plus(Duration.ofHours(24));
        }
        long buffer = expiresInSeconds > 300 ? 60L : Math.max(5L, expiresInSeconds / 5);
        long effectiveSeconds = expiresInSeconds - buffer;
        if (effectiveSeconds < 1) {
            effectiveSeconds = 1;
        }
        return Instant.now().plusSeconds(effectiveSeconds);
    }

    private static RestAuthConfig authConfig() {
        return AgentRTProp.INSTANCE.getRest().getAuth();
    }
}
