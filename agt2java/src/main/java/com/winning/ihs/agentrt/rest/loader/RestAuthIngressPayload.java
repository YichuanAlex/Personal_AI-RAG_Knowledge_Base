package com.winning.ihs.agentrt.rest.loader;

/**
 * 从 HTTP Cookie / Header 解析出的 REST 登录快照（尚未写入 session）。
 */
public record RestAuthIngressPayload(
        String bearerToken,
        String userCode,
        String loginUrl,
        String currentOrgId,
        String orgName,
        String hospitalSoid,
        String hospitalAreaId,
        Long expireTimeEpochMs
) {
    public boolean hasToken() {
        return bearerToken != null && !bearerToken.isBlank();
    }
}
