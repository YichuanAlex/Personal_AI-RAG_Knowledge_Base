package com.winning.ihs.agentrt.core.mcpsdk;

/**
    * OAuth provider 配置 record — 替代原手写 getter/setter 空壳类
    * 封装 OAuth 认证提供商的完整配置信息，包括客户端ID、密钥、授权端点、令牌端点、作用域和回调地址
 */
public record McpOAuthProvider(
        String name,
        String clientId,
        String clientSecret,
        String authorizationEndpoint,
        String tokenEndpoint,
        String scope,
        String redirectUri
) {
    /** 兼容 YAML 反序列化的空构造器 */
    public McpOAuthProvider() {
        this(null, null, null, null, null, null, null);
    }
}