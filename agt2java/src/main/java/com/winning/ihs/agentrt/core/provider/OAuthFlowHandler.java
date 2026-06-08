package com.winning.ihs.agentrt.core.provider;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.ProviderConfig;
import com.winning.ihs.agentrt.core.provider.AuthModels.OAuthConfig;
import com.winning.ihs.agentrt.core.provider.AuthModels.OAuthAuthorization;
import com.winning.ihs.agentrt.core.provider.AuthModels.OAuthCallbackResult;
import com.winning.ihs.agentrt.core.provider.AuthModels.PendingOAuth;
import com.winning.ihs.agentrt.core.provider.AuthModels.WellKnownConfig;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Map;
/**
    * OAuth 认证流程处理器，负责构建授权 URL、处理回调以及令牌存储
    * 支持 authorize → callback → token 存储 → refresh 完整 OAuth 流程
 */
class OAuthFlowHandler {
    private static final Logger log = LoggerFactory.getLogger(OAuthFlowHandler.class); // 日志记录器
    private final Map<String, ProviderAuthManager.AuthState> authStates; // 各 Provider 的认证状态映射
    private final Map<String, PendingOAuth> pendingOAuths; // 正在进行中的 OAuth 授权映射
    private final SecureRandom secureRandom; // 安全随机数生成器，用于生成 state 参数
    private final AuthPersistence persistence; // 认证持久化服务
    private final OAuthTokenRefresher tokenRefresher; // OAuth 令牌刷新器
    /** 构造 OAuth 流程处理器 */
    OAuthFlowHandler(Map<String, ProviderAuthManager.AuthState> authStates,
                     Map<String, PendingOAuth> pendingOAuths,
                     SecureRandom secureRandom,
                     AuthPersistence persistence) {
        this.authStates = authStates;
        this.pendingOAuths = pendingOAuths;
        this.secureRandom = secureRandom;
        this.persistence = persistence;
        this.tokenRefresher = new OAuthTokenRefresher(authStates, persistence);
    }
    /** 构建 OAuth 授权 URL，返回授权地址、认证方式和操作指引 */
    public OAuthAuthorization buildAuthorizeUrl(String providerId, String method) {
        // 获取该 Provider 的 OAuth 配置
        OAuthConfig oauthConfig = getOAuthConfig(providerId);
        if (oauthConfig == null) return null;
        // 生成随机 state 参数用于 CSRF 防护
        String state = generateRandomState();
        // 确定认证方式，默认为 "code"（手动授权码模式）
        String authMethod = (method != null && !method.isEmpty()) ? method : "code";
        // 拼接 OAuth 授权 URL
        StringBuilder urlBuilder = new StringBuilder(oauthConfig.authUrl);
        urlBuilder.append("?response_type=code"); // 授权码模式
        urlBuilder.append("&client_id=").append(URLEncoder.encode(oauthConfig.clientId, StandardCharsets.UTF_8)); // 客户端 ID
        urlBuilder.append("&redirect_uri=").append(URLEncoder.encode(oauthConfig.redirectUri, StandardCharsets.UTF_8)); // 回调地址
        urlBuilder.append("&state=").append(URLEncoder.encode(state, StandardCharsets.UTF_8)); // CSRF 防护参数
        // 添加 scope 参数（如有）
        if (oauthConfig.scopes != null && !oauthConfig.scopes.isEmpty()) {
            urlBuilder.append("&scope=").append(URLEncoder.encode(oauthConfig.scopes, StandardCharsets.UTF_8));
        }
        // 将 pending OAuth 信息保存，用于回调时校验
        PendingOAuth pending = new PendingOAuth(urlBuilder.toString(), state, authMethod, oauthConfig);
        pendingOAuths.put(providerId, pending);
        // 根据认证方式生成操作指引文本
        String instructions = authMethod.equals("auto")
                ? "Authorization URL generated. The browser will redirect automatically upon approval."
                : "Open the authorization URL in a browser, authorize, then send the received code to the callback endpoint.";
        return new OAuthAuthorization(urlBuilder.toString(), authMethod, instructions);
    }
    /** 处理 OAuth 回调，用授权码换取令牌 */
    public OAuthCallbackResult handleCallback(String providerId, String code, String state) {
        // 获取该 Provider 的 pending OAuth 信息
        PendingOAuth pending = pendingOAuths.get(providerId);
        if (pending == null) {
            // 无对应的 pending 授权记录
            return new OAuthCallbackResult(false, "No pending OAuth authorization for provider: " + providerId);
        }
        // 校验 state 参数，防止 CSRF 攻击
        if (state != null && !state.equals(pending.state)) {
            pendingOAuths.remove(providerId);
            return new OAuthCallbackResult(false, "OAuth state mismatch");
        }
        // 校验授权码是否存在
        if (code == null || code.isEmpty()) {
            return new OAuthCallbackResult(false, "Missing authorization code");
        }
        // 获取 OAuth 配置中的令牌端点
        OAuthConfig oauthConfig = pending.oauthConfig;
        if (oauthConfig.tokenUrl == null || oauthConfig.tokenUrl.isEmpty()) {
            // 未配置令牌端点
            pendingOAuths.remove(providerId);
            return new OAuthCallbackResult(false, "No token endpoint configured");
        }
        try {
            // 构建令牌交换请求体（authorization_code 模式）
            String formBody = "grant_type=authorization_code"
                    + "&code=" + URLEncoder.encode(code, StandardCharsets.UTF_8)
                    + "&client_id=" + URLEncoder.encode(oauthConfig.clientId, StandardCharsets.UTF_8)
                    + "&redirect_uri=" + URLEncoder.encode(oauthConfig.redirectUri, StandardCharsets.UTF_8);
            // 发送 HTTP POST 请求到令牌端点换取令牌
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(oauthConfig.tokenUrl))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(formBody))
                    .build();
            HttpClient httpClient = HttpClient.newBuilder()
                    .connectTimeout(java.time.Duration.ofSeconds(15))
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 200) {
                // 令牌交换成功，解析响应中的令牌信息
                String body = response.body();
                String accessToken = AuthPersistence.extractJsonString(body, "access_token"); // 访问令牌
                String refreshToken = AuthPersistence.extractJsonString(body, "refresh_token"); // 刷新令牌
                String expiresInStr = AuthPersistence.extractJsonString(body, "expires_in"); // 过期时间（秒）
                String scope = AuthPersistence.extractJsonString(body, "scope"); // 授权范围
                if (accessToken != null) {
                    // 计算令牌过期时间点
                    Instant expiresAt = null;
                    if (expiresInStr != null) {
                        expiresAt = Instant.now().plusSeconds(Long.parseLong(expiresInStr));
                    }
                    // 存储令牌并持久化，清除 pending 授权记录
                    storeTokensInternal(providerId, accessToken, refreshToken, expiresAt, scope);
                    pendingOAuths.remove(providerId);
                    return new OAuthCallbackResult(true, null);
                }
                // 访问令牌缺失，令牌交换失败
                pendingOAuths.remove(providerId);
                return new OAuthCallbackResult(false, "Token response missing access_token");
            }
            // HTTP 状态码非 200，令牌交换失败
            pendingOAuths.remove(providerId);
            return new OAuthCallbackResult(false, "Token exchange failed (HTTP " + response.statusCode() + ")");
        } catch (Exception e) {
            // 令牌交换过程发生异常
            pendingOAuths.remove(providerId);
            return new OAuthCallbackResult(false, "Token exchange error: " + e.getMessage());
        }
    }
    /** 内部方法：存储令牌到认证状态映射并持久化 */
    private void storeTokensInternal(String providerId, String accessToken, String refreshToken,
                                      Instant expiresAt, String scope) {
        // 获取或创建该 Provider 的认证状态
        ProviderAuthManager.AuthState state = authStates.computeIfAbsent(providerId,
                k -> new ProviderAuthManager.AuthState());
        state.accessToken = accessToken;
        state.refreshToken = refreshToken;
        state.expiresAt = expiresAt;
        state.scope = scope;
        state.authMethod = "oauth"; // 标记认证方式为 OAuth
        state.lastUpdated = Instant.now(); // 记录最后更新时间
        persistence.persistAuth(); // 持久化认证状态到文件
    }
    /** 获取指定 Provider 的 OAuth 配置，支持 Well-Known 自动发现 */
    OAuthConfig getOAuthConfig(String providerId) {
        // 从全局配置中获取 Provider 配置
        ProviderConfig config = AgentRTProp.INSTANCE.getProvider().get(providerId);
        if (config == null) return null;
        Map<String, String> options = config.getOptions();
        // 从配置选项中提取 OAuth 参数，兼容多种命名风格
        String clientId = options.getOrDefault("clientId", options.get("client_id")); // 客户端 ID
        if (clientId == null || clientId.isEmpty()) return null;
        String authUrl = options.getOrDefault("authUrl", options.get("authorizationEndpoint")); // 授权端点
        String tokenUrl = options.getOrDefault("tokenUrl", options.get("tokenEndpoint")); // 令牌端点
        // 授权端点未配置时，尝试通过 Well-Known 发现自动获取
        if (authUrl == null) {
            WellKnownConfig wk = tokenRefresher.discoverWellKnown(providerId);
            if (wk != null) {
                authUrl = wk.authorizationEndpoint;
                tokenUrl = wk.tokenEndpoint;
            }
        }
        // 授权端点仍然无法获取，该 Provider 不支持 OAuth
        if (authUrl == null) return null;
        String scopes = options.getOrDefault("scope", options.getOrDefault("scopes", "")); // 授权范围
        String redirectUri = options.getOrDefault("redirectUri", buildDefaultRedirectUri(providerId)); // 回调地址
        return new OAuthConfig(clientId, authUrl, tokenUrl, scopes, redirectUri);
    }
    /** 构建默认的 OAuth 回调 URI，基于本地服务端口和 Provider ID */
    String buildDefaultRedirectUri(String providerId) {
        AgentRTProp props = AgentRTProp.INSTANCE;
        return "http://localhost:" + props.getServer().getPort() + "/agentrt/provider/" + providerId + "/oauth/callback";
    }
    /** 生成随机 state 参数，用于 OAuth CSRF 防护（32 字节 = 64 位十六进制字符串） */
    String generateRandomState() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        StringBuilder sb = new StringBuilder(64);
        for (byte b : bytes) sb.append(String.format("%02x", b));
        return sb.toString();
    }
    /** 委托令牌刷新器尝试刷新指定 Provider 的令牌 */
    void tryRefreshToken(String providerId) {
        tokenRefresher.tryRefreshToken(providerId);
    }
}