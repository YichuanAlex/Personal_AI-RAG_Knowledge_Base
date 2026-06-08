package com.winning.ihs.agentrt.core.provider;

/**
    * OAuth code 缺失错误
    * 当 "code" 流回调未提供授权码时抛出
    * NamedError.create("ProviderAuthOauthCodeMissing", {providerID: z.string()})
 */
public class OauthCodeMissing extends RuntimeException {
    private final String providerID;

    public OauthCodeMissing(String providerID) {
        super("Missing authorization code for provider: " + providerID);
        this.providerID = providerID;
    }

    public String getProviderID() { return providerID; }
}