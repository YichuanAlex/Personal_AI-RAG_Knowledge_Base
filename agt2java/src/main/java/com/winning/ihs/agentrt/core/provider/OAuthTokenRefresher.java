package com.winning.ihs.agentrt.core.provider;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.ProviderConfig;
import com.winning.ihs.agentrt.core.provider.AuthModels.WellKnownConfig;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;

/**
    * OAuth 令牌刷新器，负责 Well-Known 端点发现和令牌自动刷新
    * 当访问令牌过期时，使用刷新令牌换取新的访问令牌
 */
class OAuthTokenRefresher {
    private static final Logger log = LoggerFactory.getLogger(OAuthTokenRefresher.class); // 日志记录器
    private final Map<String, ProviderAuthManager.AuthState> authStates; // 各 Provider 的认证状态映射
    private final AuthPersistence persistence; // 认证持久化服务

    /** 构造令牌刷新器 */
    OAuthTokenRefresher(Map<String, ProviderAuthManager.AuthState> authStates, AuthPersistence persistence) {
        this.authStates = authStates;
        this.persistence = persistence;
    }

    /** 通过 Well-Known 端点发现 OAuth 配置（授权端点和令牌端点） */
    WellKnownConfig discoverWellKnown(String providerId) {
        // 从全局配置中获取 Provider 配置
        ProviderConfig config = AgentRTProp.INSTANCE.getProvider().get(providerId);
        if (config == null) return null;
        // 获取 Provider 的 baseURL
        String baseURL = config.getOptions().get("baseURL");
        if (baseURL == null) return null;
        try {
            // 向 baseURL 的 Well-Known 端点发送 GET 请求
            HttpClient httpClient = HttpClient.newBuilder()
                    .connectTimeout(java.time.Duration.ofSeconds(10)).build();
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(baseURL + "/.well-known/openid-configuration")).GET().build(); // OpenID 标准发现端点
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 200) {
                // 解析 Well-Known 配置响应
                String body = response.body();
                String authEndpoint = AuthPersistence.extractJsonString(body, "authorization_endpoint"); // 授权端点
                String tokenEndpoint = AuthPersistence.extractJsonString(body, "token_endpoint"); // 令牌端点
                // 两个端点都存在时才构建 WellKnownConfig
                if (authEndpoint != null && tokenEndpoint != null) {
                    WellKnownConfig wk = new WellKnownConfig();
                    wk.authorizationEndpoint = authEndpoint;
                    wk.tokenEndpoint = tokenEndpoint;
                    return wk;
                }
            }
        } catch (Exception e) {
            log.warn("Well-known discovery failed for {}: {}", providerId, e.getMessage());
        }
        return null;
    }

    /** 尝试使用刷新令牌获取新的访问令牌 */
    void tryRefreshToken(String providerId) {
        // 获取该 Provider 的认证状态
        ProviderAuthManager.AuthState state = authStates.get(providerId);
        // 无认证状态或无刷新令牌时直接返回
        if (state == null || state.refreshToken == null) return;
        // 获取 Provider 配置
        ProviderConfig config = AgentRTProp.INSTANCE.getProvider().get(providerId);
        if (config == null) return;
        // 获取令牌端点配置
        String tokenEndpoint = config.getOptions().get("tokenEndpoint");
        if (tokenEndpoint == null) return;
        try {
            // 构建令牌刷新请求体（refresh_token 模式）
            HttpClient httpClient = HttpClient.newBuilder()
                    .connectTimeout(java.time.Duration.ofSeconds(10)).build();
            String formBody = "grant_type=refresh_token&refresh_token=" +
                    URLEncoder.encode(state.refreshToken, StandardCharsets.UTF_8);
            // 发送刷新令牌请求到令牌端点
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(tokenEndpoint))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(formBody)).build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 200) {
                // 解析刷新令牌响应
                String body = response.body();
                String newAccessToken = AuthPersistence.extractJsonString(body, "access_token"); // 新的访问令牌
                if (newAccessToken != null) {
                    // 更新认证状态中的访问令牌
                    state.accessToken = newAccessToken;
                    String newRefreshToken = AuthPersistence.extractJsonString(body, "refresh_token"); // 新的刷新令牌（可能随刷新一起更新）
                    if (newRefreshToken != null) state.refreshToken = newRefreshToken;
                    String expiresIn = AuthPersistence.extractJsonString(body, "expires_in"); // 新令牌的过期时间（秒）
                    if (expiresIn != null) state.expiresAt = Instant.now().plusSeconds(Long.parseLong(expiresIn)); // 计算过期时间点
                    state.lastUpdated = Instant.now(); // 更新最后修改时间
                    persistence.persistAuth(); // 持久化认证状态
                }
            }
        } catch (Exception e) {
            log.warn("Token refresh failed for {}: {}", providerId, e.getMessage());
        }
    }
}