package com.winning.ihs.agentrt.core.mcpsdk;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
    * MCP OAuth 流程管理 — PKCE 授权码流程
    * 管理 MCP 服务端 OAuth 认证的完整流程：构建授权 URL、跟踪授权状态、处理回调结果
    * 使用 PKCE（Proof Key for Code Exchange）增强安全性，防止授权码拦截攻击
    * OAuthConfig → record（不可变配置）
    * OAuthState → 可变类（流程中需要动态更新状态）
    * OAuthStatus → enum（替代原 String "pending"/"completed"/"failed"）
 */
public class McpOAuthFlow {
    private static final Logger log = LoggerFactory.getLogger(McpOAuthFlow.class);

    /** OAuth 授权状态枚举 — PENDING（等待授权）、COMPLETED（授权完成）、FAILED（授权失败） */
    public enum OAuthStatus { PENDING, COMPLETED, FAILED }

    /** OAuth 配置 record — 封装 OAuth 认证所需的全部不可变配置参数 */
    public record OAuthConfig(
            String clientId,
            String clientSecret,
            String authorizationEndpoint,
            String tokenEndpoint,
            String scope,
            String redirectUri
    ) {}

    /** OAuth 状态类 — 封装单个 OAuth 流程的运行时状态（可变，流程中需动态更新令牌和状态） */
    public static class OAuthState {
        private String serverName;       // MCP 服务端名称
        private String stateToken;       // 状态令牌（防止 CSRF 攻击）
        private String codeVerifier;     // PKCE code verifier
        private String authorizationUrl; // 授权跳转 URL
        private String accessToken;      // 访问令牌
        private String refreshToken;     // 刷新令牌
        private long expiresAt;          // 令牌过期时间戳
        private OAuthStatus status;      // 当前授权流程状态

        public OAuthState() {}

        // getter/setter
        public String getServerName() { return serverName; }
        public void setServerName(String serverName) { this.serverName = serverName; }
        public String getStateToken() { return stateToken; }
        public void setStateToken(String stateToken) { this.stateToken = stateToken; }
        public String getCodeVerifier() { return codeVerifier; }
        public void setCodeVerifier(String codeVerifier) { this.codeVerifier = codeVerifier; }
        public String getAuthorizationUrl() { return authorizationUrl; }
        public void setAuthorizationUrl(String authorizationUrl) { this.authorizationUrl = authorizationUrl; }
        public String getAccessToken() { return accessToken; }
        public void setAccessToken(String accessToken) { this.accessToken = accessToken; }
        public String getRefreshToken() { return refreshToken; }
        public void setRefreshToken(String refreshToken) { this.refreshToken = refreshToken; }
        public long getExpiresAt() { return expiresAt; }
        public void setExpiresAt(long expiresAt) { this.expiresAt = expiresAt; }
        public OAuthStatus getStatus() { return status; }
        public void setStatus(OAuthStatus status) { this.status = status; }
    }

    private static final Map<String, OAuthState> serverStates = new ConcurrentHashMap<>(); // 按服务端名称索引的 OAuth 状态映射

    /** 启动 OAuth 流程 — 构建 PKCE 授权 URL */
    public static OAuthState start(String serverName, OAuthConfig config) {
        OAuthState state = new OAuthState();
        state.setServerName(serverName);
        state.setStateToken(java.util.UUID.randomUUID().toString());
        state.setStatus(OAuthStatus.PENDING);

        String codeVerifier = generateCodeVerifier();
        state.setCodeVerifier(codeVerifier);

        try {
            String encodedClientId = URLEncoder.encode(config.clientId(), StandardCharsets.UTF_8);
            String encodedState = URLEncoder.encode(state.getStateToken(), StandardCharsets.UTF_8);
            String encodedScope = URLEncoder.encode(config.scope(), StandardCharsets.UTF_8);
            String encodedRedirect = URLEncoder.encode(config.redirectUri(), StandardCharsets.UTF_8);
            String encodedCodeChallenge = URLEncoder.encode(generateCodeChallenge(codeVerifier), StandardCharsets.UTF_8);

            state.setAuthorizationUrl(config.authorizationEndpoint() +
                    "?client_id=" + encodedClientId +
                    "&response_type=code" +
                    "&scope=" + encodedScope +
                    "&state=" + encodedState +
                    "&redirect_uri=" + encodedRedirect +
                    "&code_challenge=" + encodedCodeChallenge +
                    "&code_challenge_method=S256");
        } catch (Exception e) {
            log.error("Failed to build OAuth URL for {}: {}", serverName, e.getMessage());
            state.setAuthorizationUrl(config.authorizationEndpoint() +
                    "?client_id=" + config.clientId() +
                    "&response_type=code" +
                    "&scope=" + config.scope() +
                    "&state=" + state.getStateToken());
        }

        serverStates.put(serverName, state);
        log.info("OAuth flow started for {}: state={}, url={}", serverName, state.getStateToken(), state.getAuthorizationUrl());
        return state;
    }

    /** 获取指定服务端的 OAuth 状态 */
    public static OAuthState getState(String serverName) {
        return serverStates.get(serverName);
    }

    /** 完成 OAuth 流程 — 接收授权码后标记状态为 COMPLETED */
    public static OAuthState complete(String serverName, String code) {
        OAuthState state = serverStates.get(serverName);
        if (state == null) {
            log.warn("No OAuth state found for server: {}", serverName);
            return null;
        }
        state.setStatus(OAuthStatus.COMPLETED);
        log.info("OAuth flow completed for server: {}", serverName);
        return state;
    }

    /** 检查令牌是否已过期 — 当前时间超过 expiresAt 即视为过期 */
    public static boolean isTokenExpired(String serverName) {
        OAuthState state = serverStates.get(serverName);
        return state != null && System.currentTimeMillis() >= state.getExpiresAt();
    }

    /** PKCE code verifier — RFC 7636 */
    private static String generateCodeVerifier() {
        byte[] bytes = new byte[32];
        new java.security.SecureRandom().nextBytes(bytes);
        return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** PKCE code challenge (S256) */
    private static String generateCodeChallenge(String codeVerifier) {
        try {
            java.security.MessageDigest sha256 = java.security.MessageDigest.getInstance("SHA-256");
            byte[] hash = sha256.digest(codeVerifier.getBytes(StandardCharsets.UTF_8));
            return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(hash);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 not available", e);
        }
    }
}