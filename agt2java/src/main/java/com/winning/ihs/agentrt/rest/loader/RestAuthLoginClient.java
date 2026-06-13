package com.winning.ihs.agentrt.rest.loader;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.core.config.RestAuthConfig;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/** confusion_login 客户端 — 供全局 RestAuthProvider 与会话级 SessionRestAuthService 共用 */
public final class RestAuthLoginClient {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String LOGIN_PATH = "/unauth/api/v2/base/user/confusion_login";
    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    private RestAuthLoginClient() {}

    public record LoginResult(String accessToken, Integer expiresIn, String userCode) {}

    public static LoginResult login(RestAuthConfig auth) throws Exception {
        String base = auth.getLoginUrl().endsWith("/")
                ? auth.getLoginUrl().substring(0, auth.getLoginUrl().length() - 1)
                : auth.getLoginUrl();
        String url = base + LOGIN_PATH;
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("username", WinexAuthEncryptor.resolveUsername(auth.getUsername(), auth.isPlaintextCredentials()));
        body.put("password", WinexAuthEncryptor.resolvePassword(auth.getPassword(), auth.isPlaintextCredentials()));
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

        HttpResponse<String> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
        String responseBody = response.body();
        if (responseBody == null || responseBody.isBlank()) {
            throw new IllegalStateException("登录服务返回空响应，可能原因：Portal 异常、凭据无效或请求格式不匹配");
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

    public static Instant computeExpireTime(Integer expiresInSeconds) {
        return RestAuthProvider.computeExpireTime(expiresInSeconds);
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    static class LoginResponse {
        public Boolean success;
        public Object errorDetail;
        public LoginData data;

        String errorDetailText() {
            if (errorDetail == null) return null;
            if (errorDetail instanceof String s) return s;
            try {
                return JSON.writeValueAsString(errorDetail);
            } catch (Exception ignored) {
                return errorDetail.toString();
            }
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
