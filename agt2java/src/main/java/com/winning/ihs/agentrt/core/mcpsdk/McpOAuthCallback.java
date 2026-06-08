package com.winning.ihs.agentrt.core.mcpsdk;

/**
    * OAuth 回调处理器 — 静态工具类
    * 处理 OAuth 授权服务器回调请求，接收授权码和状态令牌
 */
public final class McpOAuthCallback {

    private McpOAuthCallback() {} // 禁止实例化 — 纯静态工具类

    /** 处理 OAuth callback — 接收 authorization code 和 state token */
    public static CallbackResult handle(String code, String state) {
        return CallbackResult.success(code, state);
    }
}