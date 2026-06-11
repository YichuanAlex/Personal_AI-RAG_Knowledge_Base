package com.winning.ihs.agentrt.core.provider;

/**
 * OAuth 缺失错误 — 对应 TS 端 ProviderAuth.OauthMissing。
 * 当回调触发但 Provider 无待处理的 OAuth 状态时抛出。
 * TS: NamedError.create("ProviderAuthOauthMissing", {providerID: z.string()})
 */
public class OauthMissing extends RuntimeException {
    private final String providerID;

    public OauthMissing(String providerID) {
        super("No pending OAuth authorization for provider: " + providerID);
        this.providerID = providerID;
    }

    public String getProviderID() { return providerID; }
}