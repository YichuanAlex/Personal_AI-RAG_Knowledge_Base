package com.winning.ihs.agentrt.msg.error;

/**
 * Provider authentication error — mirrors TS MessageError.AuthError.
 */
// 提供者认证错误，对应 TS 侧的 MessageError.AuthError 类型
public class AuthError {
    private String name = "ProviderAuthError"; // 错误名称，固定为 ProviderAuthError
    private String providerID; // 提供者标识
    private String message; // 错误描述信息

    public AuthError() { }
    public AuthError(String providerID, String message) {
        this.providerID = providerID;
        this.message = message;
    }

    public String getProviderID() { return providerID; }
    public void setProviderID(String providerID) { this.providerID = providerID; }

    // 构建器模式入口
    public static AuthErrorBuilder builder() { return new AuthErrorBuilder(); }

    // 认证错误的构建器类
    public static class AuthErrorBuilder {
        private String providerID; // 待构建的提供者标识
        private String message; // 待构建的错误信息
        public AuthErrorBuilder providerID(String providerID) { this.providerID = providerID; return this; } // 设置提供者标识
        public AuthErrorBuilder message(String message) { this.message = message; return this; } // 设置错误信息
        // 构建并返回 AuthError 实例
        public AuthError build() { return new AuthError(providerID, message); }
    }
}