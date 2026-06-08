package com.winning.ihs.agentrt.core.provider;

import java.time.Instant;
import java.util.List;

/**
    * Provider 认证数据类 — 包含认证相关的 record/class
    * 从 ProviderAuthManager 提取出的独立数据结构定义
 */
public class AuthModels {

    private AuthModels() {} // 工具类，禁止实例化

    public record AuthStatus(String providerId, String authMethod, boolean valid, Instant expiresAt) {}
    public record AuthMethod(String type, String label) {}
    public record OAuthAuthorization(String url, String method, String instructions) {}
    public record OAuthCallbackResult(boolean success, String error) {}

    public static class OAuthConfig {
        public final String clientId, authUrl, tokenUrl, scopes, redirectUri;
        public OAuthConfig(String clientId, String authUrl, String tokenUrl, String scopes, String redirectUri) {
            this.clientId = clientId;
            this.authUrl = authUrl;
            this.tokenUrl = tokenUrl;
            this.scopes = scopes;
            this.redirectUri = redirectUri;
        }
    }

    public static class PendingOAuth {
        public final String authorizeUrl, state, method;
        public final OAuthConfig oauthConfig;
        public PendingOAuth(String authorizeUrl, String state, String method, OAuthConfig oauthConfig) {
            this.authorizeUrl = authorizeUrl;
            this.state = state;
            this.method = method;
            this.oauthConfig = oauthConfig;
        }
    }

    public static class WellKnownConfig {
        String authorizationEndpoint;
        String tokenEndpoint;
        String issuer;
        List<String> scopesSupported;
    }
}