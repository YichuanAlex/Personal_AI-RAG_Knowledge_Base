package com.winning.ihs.agentrt.core.mcpsdk;

import com.winning.ihs.agentrt.core.provider.ProviderAuthManager;
import org.springframework.stereotype.Component;

/**
    * MCP 认证管理 — 处理 MCP server 连接的鉴权信息
    * 支持 API Key 和 OAuth 两种认证方式，委托 ProviderAuthManager 检索凭证
    * 根据服务端名称查询对应的认证方式，优先使用 OAuth 令牌，其次使用 API Key
 */
@Component
public class McpAuth {

    /** 认证类型枚举 — OAUTH（OAuth 令牌）、API_KEY（API 密钥）、NONE（无需认证） */
    public enum AuthType { OAUTH, API_KEY, NONE }

    /**
        * 获取 MCP server 的认证信息 — 优先检查 OAuth 令牌，其次检查 API Key
     */
    public AuthInfo getAuthInfo(String serverName) {
        ProviderAuthManager authManager = ProviderAuthManager.INSTANCE;
        String apiKey = authManager.getApiKey(serverName);
        String accessToken = authManager.getAccessToken(serverName);

        if (accessToken != null) {
            return new AuthInfo(AuthType.OAUTH, accessToken, null);
        }
        if (apiKey != null) {
            return new AuthInfo(AuthType.API_KEY, apiKey, null);
        }
        return new AuthInfo(AuthType.NONE, null, null);
    }

    /**
        * 判断 MCP server 是否需要认证 — 认证类型非 NONE 即需认证
     */
    public boolean requiresAuth(String serverName) {
        return getAuthInfo(serverName).type() != AuthType.NONE;
    }

    /** 认证信息 record — 包含认证类型、令牌和作用域 */
    public record AuthInfo(AuthType type, String token, String scope) {}
}