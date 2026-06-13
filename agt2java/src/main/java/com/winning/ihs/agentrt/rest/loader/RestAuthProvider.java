package com.winning.ihs.agentrt.rest.loader;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.RestAuthConfig;
import com.winning.ihs.agentrt.core.config.RestConfig;
import com.winning.ihs.agentrt.core.shedule.TokenRefreshScheduler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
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
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String LOGIN_PATH = "/unauth/api/v2/base/user/confusion_login";
    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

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
            LoginResult result = login(auth);
            if (result != null && result.accessToken() != null && !result.accessToken().isBlank()) {
                bearerToken = normalizeBearer(result.accessToken());
                expireTime = computeExpireTime(result.expiresIn());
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

    private LoginResult login(RestAuthConfig auth) throws Exception {
        String base = auth.getLoginUrl().endsWith("/")
                ? auth.getLoginUrl().substring(0, auth.getLoginUrl().length() - 1)
                : auth.getLoginUrl();
        String url = base + LOGIN_PATH;
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("username", auth.getUsername());
        body.put("password", auth.getPassword());
        body.put("currentOrgId", auth.getCurrentOrgId());
        body.put("orgName", auth.getOrgName());
        body.put("hospitalSOID", auth.getHospitalSoid());
        body.put("locationId", "");
        body.put("locationName", "");
        body.put("ipAddress", "");
        body.put("macAddress", "");
        body.put("mfaCode", "");

        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofMillis(Math.max(auth.getLoginTimeoutMs(), 3000)))
                .header("Accept", "application/json")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)))
                .build();

        log.info("Rest auth: POST {}", url);
        HttpResponse<String> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
        String responseBody = response.body();
        if (responseBody == null || responseBody.isBlank()) {
            String hint = "登录服务返回空响应，可能原因：1)Portal服务异常；2)凭据无效或已过期；3)请求格式不匹配";
            log.warn("Rest auth: confusion_login returned empty body (HTTP {}), url={}", response.statusCode(), url);
            throw new IllegalStateException(hint);
        }
        if (response.statusCode() >= 400) {
            throw new IllegalStateException("HTTP " + response.statusCode() + ": " + responseBody);
        }
        LoginResponse loginResponse = JSON.readValue(response.body(), LoginResponse.class);
        if (loginResponse == null || !Boolean.TRUE.equals(loginResponse.success) || loginResponse.data == null) {
            String detail = loginResponse != null ? loginResponse.errorDetailText() : "empty response";
            throw new IllegalStateException("login failed: " + detail);
        }
        LoginData data = loginResponse.data;
        return new LoginResult(data.accessToken, data.expiresIn, data.userCode);
    }

    private static RestAuthConfig authConfig() {
        return AgentRTProp.INSTANCE.getRest().getAuth();
    }

    private record LoginResult(String accessToken, Integer expiresIn, String userCode) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    static class LoginResponse {
        public Boolean success;
        public Object errorDetail;
        public LoginData data;

        String errorDetailText() {
            if (errorDetail == null) return null;
            if (errorDetail instanceof String s) return s;
            try { return JSON.writeValueAsString(errorDetail); }
            catch (Exception ignored) { return errorDetail.toString(); }
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    static class LoginData {
        @JsonProperty("access_token")
        public String accessToken;
        @JsonProperty("expires_in")
        public Integer expiresIn;
        public String userCode;
    }
}
