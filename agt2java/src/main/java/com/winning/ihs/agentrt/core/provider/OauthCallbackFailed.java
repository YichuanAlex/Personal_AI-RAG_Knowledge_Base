package com.winning.ihs.agentrt.core.provider;

/**
    * OAuth 回调失败错误
    * 当 OAuth token 交换失败时抛出（Provider 拒绝 code、网络错误等）
    * NamedError.create("ProviderAuthOauthCallbackFailed", {})
 */
public class OauthCallbackFailed extends RuntimeException {
    public OauthCallbackFailed() {
        super("OAuth callback failed — token exchange was unsuccessful");
    }

    public OauthCallbackFailed(String message) {
        super(message);
    }
}