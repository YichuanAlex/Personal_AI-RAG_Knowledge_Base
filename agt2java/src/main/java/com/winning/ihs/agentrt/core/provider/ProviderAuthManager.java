package com.winning.ihs.agentrt.core.provider;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.ProviderConfig;
import com.winning.ihs.agentrt.core.storage.RunDirResolver;
import com.winning.ihs.agentrt.core.provider.AuthModels.*;

import java.nio.file.*;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
    * Provider 认证管理 — API Key 和 OAuth 两种方式
    * API Key 直接从 AgentRTProperties 配置读取
    * OAuth 支持 authorize → callback → token 存储 → refresh 完整流程
    * Token 持久化到 {sessionDir}/provider-auth.json
 */
public class ProviderAuthManager {

    private static final Logger log = LoggerFactory.getLogger(ProviderAuthManager.class); // 日志记录器

    /** 全局单例实例 */
    public static final ProviderAuthManager INSTANCE = new ProviderAuthManager();

    private final Map<String, AuthState> authStates = new ConcurrentHashMap<>(); // 各 Provider 的认证状态映射
    private final Map<String, PendingOAuth> pendingOAuths = new ConcurrentHashMap<>(); // 正在进行中的 OAuth 授权映射
    private final OAuthFlowHandler oauthFlow; // OAuth 流程处理器
    private final AuthPersistence persistence; // 认证持久化服务

    /** 私有构造器，初始化认证持久化和 OAuth 流程处理器 */
    private ProviderAuthManager() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        // 通过 RunDirResolver 统一解析会话数据目录
        String dataDir = RunDirResolver.resolveSessionDir(props).toString();
        // 认证状态持久化文件路径
        Path authFilePath = Paths.get(dataDir, "provider-auth.json");
        // 创建持久化服务和 OAuth 流程处理器
        this.persistence = new AuthPersistence(authStates, authFilePath);
        this.oauthFlow = new OAuthFlowHandler(authStates, pendingOAuths, new SecureRandom(), persistence);
        // 加载之前持久化的认证数据
        persistence.loadPersistedAuth();
    }

    // ===== 数据类（内部和外部共用） =====

    /** 认证状态数据类，保存 Provider 的令牌和认证信息 */
    public static class AuthState {
        public String accessToken; // 访问令牌
        public String refreshToken; // 刷新令牌
        public Instant expiresAt; // 令牌过期时间点
        public String scope; // 授权范围
        public String authMethod; // 认证方式（"oauth" 或 "apikey"）
        public Instant lastUpdated; // 最后更新时间

        public String getAccessToken() { return accessToken; }
        public void setAccessToken(String accessToken) { this.accessToken = accessToken; }
        public String getRefreshToken() { return refreshToken; }
        public void setRefreshToken(String refreshToken) { this.refreshToken = refreshToken; }
        public Instant getExpiresAt() { return expiresAt; }
        public void setExpiresAt(Instant expiresAt) { this.expiresAt = expiresAt; }
        public String getScope() { return scope; }
        public void setScope(String scope) { this.scope = scope; }
        public String getAuthMethod() { return authMethod; }
        public void setAuthMethod(String authMethod) { this.authMethod = authMethod; }
        public Instant getLastUpdated() { return lastUpdated; }
        public void setLastUpdated(Instant lastUpdated) { this.lastUpdated = lastUpdated; }
    }

    // ===== API Key =====

    /** 获取指定 Provider 的 API Key，优先从配置读取，其次从环境变量读取 */
    public String getApiKey(String providerId) {
        // 从 Provider 配置选项中获取 apiKey
        ProviderConfig config = AgentRTProp.INSTANCE.getProvider().get(providerId);
        if (config == null) return null;
        String apiKey = config.getOptions().get("apiKey");
        if (apiKey != null && !apiKey.isEmpty()) return apiKey;
        // 配置中无 apiKey 时，尝试从环境变量读取（格式：PROVIDER_{ID}_API_KEY）
        String envKey = "PROVIDER_" + providerId.toUpperCase().replace("-", "_") + "_API_KEY";
        return System.getenv(envKey);
    }

    // ===== OAuth 令牌 =====

    /** 获取指定 Provider 的访问令牌，过期时自动尝试刷新 */
    public String getAccessToken(String providerId) {
        // 获取认证状态
        AuthState state = authStates.get(providerId);
        if (state == null || state.accessToken == null) return null;
        // 令牌已过期时，尝试自动刷新
        if (state.expiresAt != null && Instant.now().isAfter(state.expiresAt)) {
            oauthFlow.tryRefreshToken(providerId);
        }
        // 刷新后再次检查令牌是否有效
        if (state.accessToken != null && (state.expiresAt == null || Instant.now().isBefore(state.expiresAt))) {
            return state.accessToken;
        }
        return null;
    }

    /** 存储令牌到认证状态映射并持久化 */
    public void storeTokens(String providerId, String accessToken, String refreshToken,
                            Instant expiresAt, String scope) {
        // 获取或创建该 Provider 的认证状态
        AuthState state = authStates.computeIfAbsent(providerId, k -> new AuthState());
        state.accessToken = accessToken; // 设置访问令牌
        state.refreshToken = refreshToken; // 设置刷新令牌
        state.expiresAt = expiresAt; // 设置过期时间
        state.scope = scope; // 设置授权范围
        state.authMethod = "oauth"; // 标记认证方式为 OAuth
        state.lastUpdated = Instant.now(); // 记录更新时间
        persistence.persistAuth(); // 持久化认证状态
    }

    /** 清除指定 Provider 的认证状态并持久化 */
    public void clearAuth(String providerId) {
        authStates.remove(providerId);
        persistence.persistAuth();
    }

    // ===== 认证状态 =====

    /** 获取指定 Provider 的认证状态摘要 */
    public AuthStatus getAuthStatus(String providerId) {
        // 获取认证状态
        AuthState state = authStates.get(providerId);
        // 无 OAuth 认证状态时，检查是否配置了 API Key
        if (state == null) {
            String apiKey = getApiKey(providerId);
            // 有 API Key 则状态为 "apikey"，否则为 "none"
            return new AuthStatus(providerId, apiKey != null ? "apikey" : "none", apiKey != null, null);
        }
        // 判断令牌是否仍然有效（未过期）
        boolean valid = state.accessToken != null &&
                (state.expiresAt == null || Instant.now().isBefore(state.expiresAt));
        return new AuthStatus(providerId, state.authMethod, valid, state.expiresAt);
    }

    /** 获取所有已启用 Provider 的认证状态摘要列表 */
    public List<AuthStatus> getAllAuthStatuses() {
        // 遍历所有已启用 Provider，收集认证状态
        List<AuthStatus> result = new ArrayList<>();
        for (String providerId : AgentRTProp.INSTANCE.getEnabledProviders()) {
            result.add(getAuthStatus(providerId));
        }
        return result;
    }

    // ===== OAuth（委托给 OAuthFlowHandler） =====

    /** 构建 OAuth 授权 URL（委托给 OAuthFlowHandler） */
    public OAuthAuthorization buildAuthorizeUrl(String providerId, String method) {
        return oauthFlow.buildAuthorizeUrl(providerId, method);
    }

    /** 处理 OAuth 回调，用授权码换取令牌（委托给 OAuthFlowHandler） */
    public OAuthCallbackResult handleCallback(String providerId, String code, String state) {
        return oauthFlow.handleCallback(providerId, code, state);
    }

    // ===== 认证方式 =====

    /** 获取指定 Provider 支持的认证方式列表（API Key 或 OAuth） */
    public List<AuthMethod> getAuthMethods(String providerId) {
        List<AuthMethod> methods = new ArrayList<>();
        // 获取该 Provider 的 API Key
        String apiKey = getApiKey(providerId);
        ProviderConfig config = AgentRTProp.INSTANCE.getProvider().get(providerId);
        // 配置中有 apiKey 或可获取到 apiKey 时，支持 API Key 认证
        if (apiKey != null || (config != null && config.getOptions().containsKey("apiKey"))) {
            methods.add(new AuthMethod("api", "API Key"));
        }
        // 检查是否支持 OAuth 认证（能获取到 OAuth 配置即支持）
        if (oauthFlow.getOAuthConfig(providerId) != null) {
            methods.add(new AuthMethod("oauth", "OAuth"));
        }
        return methods;
    }

    /** 获取所有已启用 Provider 的认证方式映射 */
    public Map<String, List<AuthMethod>> getAllAuthMethods() {
        // 遍历所有已启用 Provider，收集各 Provider 支持的认证方式
        Map<String, List<AuthMethod>> result = new LinkedHashMap<>();
        for (String providerId : AgentRTProp.INSTANCE.getEnabledProviders()) {
            result.put(providerId, getAuthMethods(providerId));
        }
        return result;
    }

    /** 以 API Key 方式设置认证，将 apiKey 存为访问令牌并持久化 */
    public void setApiKey(String providerId, String apiKey) {
        // 获取或创建认证状态
        AuthState state = authStates.computeIfAbsent(providerId, k -> new AuthState());
        state.accessToken = apiKey; // 将 API Key 作为访问令牌存储
        state.authMethod = "apikey"; // 标记认证方式为 API Key
        state.lastUpdated = Instant.now(); // 记录更新时间
        persistence.persistAuth(); // 持久化认证状态
    }

    /** 获取所有 Provider 的认证状态映射 */
    public Map<String, AuthState> getAuthStates() { return authStates; }
}